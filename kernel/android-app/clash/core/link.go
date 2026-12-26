package main

import (
	"context"
	"crypto/ecdh"
	"crypto/rand"
	"encoding/base64"
	"errors"
	"io"
	"net"
	"net/netip"
	"strconv"
	"sync"
	"time"

	"github.com/metacubex/mihomo/adapter/outbound"
	"github.com/metacubex/mihomo/constant"
)

// linkRequest describes the encrypted link (WireGuard) of a signed-in user to the AI server. It has
// its own process (AiLinkService.java), needs no Android VPN and carries nothing but this one target.
type linkRequest struct {
	Port       int    // on 127.0.0.1; 0 lets the system choose
	PrivateKey string // base64, made by keys()
	Address    string // this device inside the link, for example 10.88.0.2/32
	PublicKey  string // of the server
	Endpoint   string // the server's address:port
	Target     string // the AI's address:port inside the link
	MTU        int
	Keepalive  int
}

type link struct {
	listener net.Listener
	outbound *outbound.WireGuard
	target   *constant.Metadata
	mutex    sync.Mutex
	open     map[net.Conn]struct{}
}

var (
	linkMutex sync.Mutex
	current   *link
)

type keyPair struct {
	Private string `json:"private"`
	Public  string `json:"public"`
}

func keys() (keyPair, error) {
	key, err := ecdh.X25519().GenerateKey(rand.Reader)
	if err != nil {
		return keyPair{}, err
	}
	return keyPair{base64.StdEncoding.EncodeToString(key.Bytes()), base64.StdEncoding.EncodeToString(key.PublicKey().Bytes())}, nil
}

// startLink replaces the current link and returns the local port. The connection to the server is
// only made with the first request, so a health check has to follow.
func startLink(request linkRequest) (int, error) {
	linkMutex.Lock()
	defer linkMutex.Unlock()
	target, err := netip.ParseAddrPort(request.Target)
	if err != nil {
		return 0, errors.New("the AI address is not valid")
	}
	server, err := netip.ParseAddrPort(request.Endpoint)
	if err != nil {
		return 0, errors.New("the server address is not valid")
	}
	if current != nil {
		current.close()
		current = nil
	}
	tunnel, err := outbound.NewWireGuard(outbound.WireGuardOption{
		Name: "ai", Ip: request.Address, PrivateKey: request.PrivateKey, MTU: request.MTU, PersistentKeepalive: request.Keepalive,
		WireGuardPeerOption: outbound.WireGuardPeerOption{
			Server: server.Addr().String(), Port: int(server.Port()), PublicKey: request.PublicKey,
			AllowedIPs: []string{netip.PrefixFrom(target.Addr(), target.Addr().BitLen()).String()},
		},
	})
	if err != nil {
		return 0, err
	}
	listener, err := net.Listen("tcp4", net.JoinHostPort("127.0.0.1", strconv.Itoa(request.Port)))
	if err != nil {
		_ = tunnel.Close()
		return 0, err
	}
	made := &link{listener: listener, outbound: tunnel, open: map[net.Conn]struct{}{}, target: &constant.Metadata{
		NetWork: constant.TCP, DstIP: target.Addr(), DstPort: target.Port(),
	}}
	current = made
	go made.serve()
	return listener.Addr().(*net.TCPAddr).Port, nil
}

func stopLink() {
	linkMutex.Lock()
	defer linkMutex.Unlock()
	if current != nil {
		current.close()
		current = nil
	}
}

func (l *link) serve() {
	for {
		client, err := l.listener.Accept()
		if err != nil {
			return
		}
		go l.forward(client)
	}
}

// track keeps a connection so that close() can end it; false once the link is closed.
func (l *link) track(connection net.Conn) bool {
	l.mutex.Lock()
	defer l.mutex.Unlock()
	if l.open == nil {
		_ = connection.Close()
		return false
	}
	l.open[connection] = struct{}{}
	return true
}

func (l *link) drop(connection net.Conn) {
	l.mutex.Lock()
	delete(l.open, connection)
	l.mutex.Unlock()
	_ = connection.Close()
}

func (l *link) forward(client net.Conn) {
	if !l.track(client) {
		return
	}
	defer l.drop(client)
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	server, err := l.outbound.DialContext(ctx, l.target)
	cancel()
	if err != nil || !l.track(server) {
		return
	}
	defer l.drop(server)
	done := make(chan struct{}, 2)
	pass := func(to, from net.Conn) {
		_, _ = io.Copy(to, from)
		// Pass on the end of one direction; the other may still have an answer to send.
		if half, ok := to.(interface{ CloseWrite() error }); !ok || half.CloseWrite() != nil {
			_ = to.Close()
		}
		done <- struct{}{}
	}
	go pass(server, client)
	go pass(client, server)
	<-done
	<-done
}

func (l *link) close() {
	_ = l.listener.Close()
	l.mutex.Lock()
	open := l.open
	l.open = nil
	l.mutex.Unlock()
	for connection := range open {
		_ = connection.Close()
	}
	_ = l.outbound.Close()
}
