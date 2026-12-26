package main

import (
	"bufio"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"os"
	"strings"
	"testing"
	"time"

	"github.com/metacubex/mipstack"
	"github.com/metacubex/wireguard-go/conn"
	"github.com/metacubex/wireguard-go/device"
	"github.com/metacubex/wireguard-go/tun"
)

// serverTun is the server's end of the link: a network of its own inside this test.
type serverTun struct {
	*mipstack.Stack
	events chan tun.Event
}

func (s serverTun) File() *os.File           { return nil }
func (s serverTun) Events() <-chan tun.Event { return s.events }
func (s serverTun) Close() error             { close(s.events); return s.Stack.Close() }

func hexKey(t *testing.T, key string) string {
	t.Helper()
	data, err := base64.StdEncoding.DecodeString(key)
	if err != nil {
		t.Fatal(err)
	}
	return hex.EncodeToString(data)
}

func newKeys(t *testing.T) (pair keyPair) {
	t.Helper()
	result, problem := ask(t, map[string]any{"action": "keys"})
	if problem != "" || json.Unmarshal(result, &pair) != nil {
		t.Fatal(problem)
	}
	return pair
}

// serve runs a WireGuard server for that client with an HTTP server at 10.88.0.1:80 inside.
func serve(t *testing.T, server keyPair, client string, handler http.Handler) (endpoint string) {
	t.Helper()
	stack, err := mipstack.New(mipstack.Config{LocalAddresses: []netip.Prefix{netip.MustParsePrefix("10.88.0.1/32")}, MTU: 1380})
	if err != nil {
		t.Fatal(err)
	}
	if err = stack.Start(); err != nil {
		t.Fatal(err)
	}
	peer := device.NewDevice(serverTun{stack, make(chan tun.Event, 1)}, conn.NewDefaultBind(), &device.Logger{
		Verbosef: func(string, ...any) {}, Errorf: func(string, ...any) {},
	}, 1)
	t.Cleanup(peer.Close)
	probe, err := net.ListenPacket("udp4", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	port := probe.LocalAddr().(*net.UDPAddr).Port
	_ = probe.Close()
	if err = peer.IpcSet(fmt.Sprintf("private_key=%s\nlisten_port=%d\npublic_key=%s\nallowed_ip=10.88.0.2/32\n",
		hexKey(t, server.Private), port, hexKey(t, client))); err != nil {
		t.Fatal(err)
	}
	if err = peer.Up(); err != nil {
		t.Fatal(err)
	}
	listener, err := stack.ListenTCP(t.Context(), "tcp4", netip.MustParseAddrPort("10.88.0.1:80"))
	if err != nil {
		t.Fatal(err)
	}
	go http.Serve(listener, handler)
	return fmt.Sprintf("127.0.0.1:%d", port)
}

func TestLink(t *testing.T) {
	server, client := newKeys(t), newKeys(t)
	next := make(chan struct{})
	handler := http.NewServeMux()
	handler.HandleFunc("/health", func(answer http.ResponseWriter, request *http.Request) {
		fmt.Fprint(answer, "ok "+strings.Split(request.RemoteAddr, ":")[0])
	})
	handler.HandleFunc("/echo", func(answer http.ResponseWriter, request *http.Request) { io.Copy(answer, request.Body) })
	handler.HandleFunc("/stream", func(answer http.ResponseWriter, request *http.Request) {
		for part := range 3 {
			fmt.Fprintf(answer, "part %d\n", part)
			answer.(http.Flusher).Flush()
			<-next // The next part only follows once the client has this one.
		}
	})
	endpoint := serve(t, server, client.Public, handler)
	request := map[string]any{"privateKey": client.Private, "publicKey": server.Public, "address": "10.88.0.2/32",
		"endpoint": endpoint, "target": "10.88.0.1:80", "mtu": 1380, "keepalive": 25}
	start := func() string {
		t.Helper()
		result, problem := ask(t, map[string]any{"action": "link", "link": request})
		if problem != "" {
			t.Fatal(problem)
		}
		return "http://127.0.0.1:" + string(result)
	}
	base := start()
	web := &http.Client{Timeout: 10 * time.Second}
	get := func(path string) string {
		t.Helper()
		answer, err := web.Get(base + path)
		if err != nil {
			t.Fatal(err)
		}
		defer answer.Body.Close()
		text, _ := io.ReadAll(answer.Body)
		return string(text)
	}
	if text := get("/health"); text != "ok 10.88.0.2" {
		t.Errorf("health: %q", text)
	}

	large := strings.Repeat("0123456789abcdef", 1<<17) // 2 MB in both directions
	answer, err := web.Post(base+"/echo", "text/plain", strings.NewReader(large))
	if err != nil {
		t.Fatal(err)
	}
	text, _ := io.ReadAll(answer.Body)
	if string(text) != large {
		t.Errorf("echo returned %d of %d bytes", len(text), len(large))
	}

	stream, err := web.Get(base + "/stream")
	if err != nil {
		t.Fatal(err)
	}
	lines := bufio.NewReader(stream.Body)
	for part := range 3 {
		if line, _ := lines.ReadString('\n'); line != fmt.Sprintf("part %d\n", part) {
			t.Errorf("stream: %q", line)
		}
		next <- struct{}{}
	}
	stream.Body.Close()

	// A new link on the same port replaces the old one.
	request["port"] = json.Number(strings.TrimPrefix(base, "http://127.0.0.1:"))
	web.CloseIdleConnections()
	if again := start(); again != base {
		t.Errorf("the port changed from %s to %s", base, again)
	}
	if text := get("/health"); text != "ok 10.88.0.2" {
		t.Errorf("health of the second link: %q", text)
	}
	ask(t, map[string]any{"action": "unlink"})
	web.CloseIdleConnections()
	if _, err := web.Get(base + "/health"); err == nil {
		t.Error("the closed link still answers")
	}
}

func TestLinkRefuses(t *testing.T) {
	key := newKeys(t)
	good := map[string]any{"privateKey": key.Private, "publicKey": key.Public, "address": "10.88.0.2/32", "endpoint": "192.0.2.1:51821", "target": "10.88.0.1:80"}
	for field, wrong := range map[string]any{"privateKey": "x", "publicKey": "?", "address": "home", "endpoint": "example.com:1", "target": "10.88.0.1"} {
		request := map[string]any{}
		for name, value := range good {
			request[name] = value
		}
		request[field] = wrong
		if _, problem := ask(t, map[string]any{"action": "link", "link": request}); problem == "" {
			t.Errorf("a wrong %s was accepted", field)
			ask(t, map[string]any{"action": "unlink"})
		}
	}
}
