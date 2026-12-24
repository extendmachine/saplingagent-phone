//go:build ios

// Command core is phone control on the phone itself, as a C library for the app.
//
// iOS offers its developer services only to a paired computer. A VPN app that returns packets for
// 10.7.0.1 to the phone lets the app connect to them as if it were that computer: it verifies a
// RemotePairing pairing, opens a tunnel and hands it to Pinky's iOS driver.
package main

/*
#include <stdlib.h>
*/
import "C"

import (
	"context"
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"sync"
	"time"
	"unsafe"

	"github.com/DIYgod/pinky/internal/driver"
	"github.com/DIYgod/pinky/internal/driver/ios"
	"github.com/DIYgod/pinky/ios/rppair"
	"github.com/DIYgod/pinky/ios/sapling/actions"
)

func main() {}

// Codes the app shows its own text for.
const (
	codeUnreachable = "UNREACHABLE" // nothing answers at the address: the loopback VPN is off
	codeUnpaired    = "UNPAIRED"    // no pairing, or the phone forgot it
	codeFailed      = "FAILED"
)

type request struct {
	Action  string          `json:"action"`
	Input   json.RawMessage `json:"input"`
	Seconds float64         `json:"seconds"` // time limit
	Address string          `json:"address"` // remotepairingd through the loopback
	Pairing string          `json:"pairing"` // the pairing file, base64
	Width   float64         `json:"width"`   // of the upright screen in points
}

var (
	mu     sync.Mutex // one connection attempt at a time
	phone  *actions.Phone
	device *ios.Device
)

func reply(v any) *C.char {
	b, err := json.Marshal(v)
	if err != nil {
		b = []byte(`{"error":{"code":"FAILED","message":"the answer could not be written"}}`)
	}
	return C.CString(string(b))
}

func failure(code string, err error) map[string]any {
	return map[string]any{"error": map[string]string{"code": code, "message": err.Error()}}
}

// SaplingCall runs one phone action, connecting first when needed. It blocks: call it off the
// main thread, and free the answer with SaplingFree.
//
//export SaplingCall
func SaplingCall(raw *C.char) *C.char {
	var r request
	if err := json.Unmarshal([]byte(C.GoString(raw)), &r); err != nil {
		return reply(failure(codeFailed, err))
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Duration(max(r.Seconds, 1)*float64(time.Second)))
	defer cancel()
	p, code, err := connected(ctx, r)
	if err != nil {
		return reply(failure(code, err))
	}
	answer, err := p.Do(ctx, r.Action, r.Input)
	if err != nil {
		if errors.Is(err, context.DeadlineExceeded) {
			err = errors.New("the phone action timed out; read the screen before trying again")
		}
		return reply(failure(codeFailed, err))
	}
	return reply(answer)
}

// SaplingDisconnect closes the connection; the next action opens a new one.
//
//export SaplingDisconnect
func SaplingDisconnect() {
	mu.Lock()
	defer mu.Unlock()
	drop()
}

//export SaplingFree
func SaplingFree(s *C.char) { C.free(unsafe.Pointer(s)) }

func drop() {
	if device != nil {
		device.Close()
	}
	device, phone = nil, nil
}

func connected(ctx context.Context, r request) (*actions.Phone, string, error) {
	mu.Lock()
	defer mu.Unlock()
	if device != nil {
		select {
		case <-device.Done(): // iOS closes connections of a suspended app
			drop()
		default:
			return phone, "", nil
		}
	}
	file, err := base64.StdEncoding.DecodeString(r.Pairing)
	if err != nil || len(file) == 0 {
		return nil, codeUnpaired, errors.New("this app is not paired with the phone")
	}
	id, err := rppair.ParseIdentity(file)
	if err != nil {
		return nil, codeUnpaired, fmt.Errorf("the pairing cannot be read: %w", err)
	}
	host, _, err := net.SplitHostPort(r.Address)
	if err != nil {
		return nil, codeFailed, err
	}
	ctx, cancel := context.WithTimeout(ctx, 20*time.Second)
	defer cancel()
	dial := func(ctx context.Context, address string) (net.Conn, error) {
		return (&net.Dialer{Timeout: 5 * time.Second}).DialContext(ctx, "tcp", address)
	}
	conn, err := dial(ctx, r.Address)
	if err != nil {
		return nil, codeUnreachable, err
	}
	// A VPN without the loopback may accept the connection and then never answer.
	verify, done := context.WithTimeout(ctx, 6*time.Second)
	session, err := rppair.Verify(verify, conn, id)
	done()
	if err != nil {
		conn.Close()
		if errors.Is(err, rppair.ErrUnknownPeer) {
			return nil, codeUnpaired, err
		}
		return nil, codeUnreachable, err
	}
	tunnel, err := session.Tunnel(ctx, func(ctx context.Context, port int) (net.Conn, error) {
		return dial(ctx, net.JoinHostPort(host, fmt.Sprint(port)))
	})
	if err != nil {
		session.Close()
		return nil, codeFailed, fmt.Errorf("the tunnel did not open: %w", err)
	}
	model, _ := session.Peer["model"].(string)
	info := driver.Info{ID: "this-phone", Platform: driver.IOS, Name: "This phone", Model: model, Connection: "loopback", Backend: "remotepairing"}
	d, err := ios.OpenOverTunnel(ctx, info, tunnel, slog.New(slog.DiscardHandler))
	if err != nil {
		session.Close()
		return nil, codeFailed, fmt.Errorf("the phone's services did not open: %w", err)
	}
	go func() { <-d.Done(); session.Close() }() // the tunnel lives as long as its pairing session
	device, phone = d, &actions.Phone{Device: d, ShortSide: r.Width}
	return phone, "", nil
}

// Pairing without a computer, iOS 27 and later: the app advertises the port as a pairable host and
// the user picks it in Settings › Privacy & Security › Developer Mode.

type pairing struct {
	listener net.Listener
	events   chan map[string]any
	ctx      context.Context
	cancel   context.CancelFunc
}

var (
	pairMu  sync.Mutex
	current *pairing
)

// SaplingPairStart listens and returns the port, name and TXT record to advertise.
//
//export SaplingPairStart
func SaplingPairStart(name *C.char) *C.char {
	SaplingPairStop()
	id, err := rppair.NewIdentity()
	if err != nil {
		return reply(failure(codeFailed, err))
	}
	irk := make([]byte, 16)
	if _, err := rand.Read(irk); err != nil {
		return reply(failure(codeFailed, err))
	}
	listener, err := net.Listen("tcp", ":0")
	if err != nil {
		return reply(failure(codeFailed, err))
	}
	host := rppair.Host{Name: C.GoString(name), Model: "Mac17,7", AltIRK: irk}
	ctx, cancel := context.WithCancel(context.Background())
	p := &pairing{listener: listener, events: make(chan map[string]any, 8), ctx: ctx, cancel: cancel}
	pairMu.Lock()
	current = p
	pairMu.Unlock()
	go p.serve(id, host)
	return reply(map[string]any{"port": listener.Addr().(*net.TCPAddr).Port, "name": id.Identifier, "txt": host.TXT(id.Identifier)})
}

// SaplingPairNext waits for the next event: {"code"}, {"problem"}, {"pairing"} or {"stopped"}.
//
//export SaplingPairNext
func SaplingPairNext() *C.char {
	pairMu.Lock()
	p := current
	pairMu.Unlock()
	if p != nil {
		if event, ok := <-p.events; ok {
			return reply(event)
		}
	}
	return reply(map[string]any{"stopped": true})
}

//export SaplingPairStop
func SaplingPairStop() {
	pairMu.Lock()
	defer pairMu.Unlock()
	if current != nil {
		current.cancel()
		current.listener.Close()
		current = nil
	}
}

func (p *pairing) send(event map[string]any) {
	select {
	case p.events <- event:
	case <-p.ctx.Done():
	}
}

func (p *pairing) serve(id rppair.Identity, host rppair.Host) {
	defer close(p.events)
	for {
		conn, err := p.listener.Accept()
		if err != nil {
			return
		}
		ctx, cancel := context.WithTimeout(p.ctx, 5*time.Minute)
		stop := context.AfterFunc(ctx, func() { conn.Close() })
		got, _, err := rppair.Respond(ctx, conn, id, host, func(code string) { p.send(map[string]any{"code": code}) })
		stop()
		cancel()
		conn.Close()
		if p.ctx.Err() != nil {
			return
		}
		var file []byte
		if err == nil {
			file, err = got.Marshal()
		}
		if err != nil {
			p.send(map[string]any{"problem": err.Error(), "wrongCode": errors.Is(err, rppair.ErrWrongPIN)})
			continue
		}
		p.send(map[string]any{"pairing": base64.StdEncoding.EncodeToString(file)})
		p.listener.Close()
		return
	}
}
