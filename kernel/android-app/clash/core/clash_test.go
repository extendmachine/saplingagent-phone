package main

import (
	"encoding/json"
	"strings"
	"testing"

	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/tunnel"
)

const example = `
mixed-port: 7890
allow-lan: true
external-controller: 0.0.0.0:9090
dns: {enable: false}
tun: {enable: true, stack: system, auto-route: true, device: utun9}
proxies:
  - {name: "🇭🇰 A", type: ss, server: 192.0.2.1, port: 443, cipher: aes-128-gcm, password: x}
  - {name: B, type: trojan, server: example.com, port: 443, password: x}
proxy-groups:
  - {name: Choose, type: select, proxies: ["🇭🇰 A", B, Auto, DIRECT]}
  - {name: Auto, type: url-test, proxies: ["🇭🇰 A", B], url: "https://www.gstatic.com/generate_204", interval: 300}
rules:
  - GEOSITE,cn,DIRECT
  - GEOIP,CN,DIRECT
  - MATCH,Choose
`

func ask(t *testing.T, request map[string]any) (json.RawMessage, string) {
	t.Helper()
	data, _ := json.Marshal(request)
	var answer struct {
		Result json.RawMessage
		Error  string
	}
	if err := json.Unmarshal(call(data), &answer); err != nil {
		t.Fatal(err)
	}
	return answer.Result, answer.Error
}

func TestProfile(t *testing.T) {
	if _, problem := ask(t, map[string]any{"action": "prepare", "home": t.TempDir(), "profile": example}); problem != "" {
		t.Fatal(problem)
	}
	general, dns := prepared.General, prepared.DNS
	if general.MixedPort != 0 || general.AllowLan || prepared.Controller.ExternalController != "" {
		t.Error("the profile still opens ports")
	}
	if !dns.Enable || dns.EnhancedMode != constant.DNSFakeIP {
		t.Error("DNS is not answered by the core")
	}
	if tun := general.Tun; !tun.Enable || tun.AutoRoute || tun.Device != "" || len(tun.Inet6Address) != 1 ||
		tun.Inet4Address[0].String() != "198.18.0.1/30" {
		t.Errorf("tun: %+v", tun)
	}
	general.Tun.Enable = false // Needs Android.
	if _, problem := ask(t, map[string]any{"action": "run"}); problem != "" {
		t.Fatal(problem)
	}
	defer stop()
	if _, problem := ask(t, map[string]any{"action": "select", "group": "Choose", "name": "B"}); problem != "" {
		t.Fatal(problem)
	}
	for _, wrong := range [][2]string{{"Auto", "B"}, {"Choose", "C"}, {"None", "B"}} {
		if _, problem := ask(t, map[string]any{"action": "select", "group": wrong[0], "name": wrong[1]}); problem == "" {
			t.Errorf("%v was accepted", wrong)
		}
	}
	result, _ := ask(t, map[string]any{"action": "groups"})
	var list []group
	if err := json.Unmarshal(result, &list); err != nil {
		t.Fatal(err)
	}
	if len(list) != 2 || list[0].Now != "B" || !list[0].Selectable || list[1].Selectable || list[0].Nodes[0].Name != "🇭🇰 A" {
		t.Errorf("groups: %+v", list)
	}
	for host, want := range map[string]string{"www.google.com": "Choose", "www.baidu.com": "DIRECT"} {
		for _, rule := range tunnel.Rules() {
			if ok, adapter := rule.Match(&constant.Metadata{Host: host}, constant.RuleMatchHelper{}); ok {
				if adapter != want {
					t.Errorf("%s goes to %s", host, adapter)
				}
				break
			}
		}
	}
}

func TestMistakes(t *testing.T) {
	for profile, want := range map[string]string{"proxies: [": "yaml", "a: 1": "no proxies", "proxies: [{name: A, type: none}]": "none"} {
		if _, problem := ask(t, map[string]any{"action": "prepare", "home": t.TempDir(), "profile": profile}); !strings.Contains(problem, want) {
			t.Errorf("%q: %q", profile, problem)
		}
	}
}

func TestSystemDNS(t *testing.T) {
	profile := strings.Replace(example, "dns: {enable: false}", "dns: {enable: true, enhanced-mode: redir-host, nameserver: [system], proxy-server-nameserver: ['dhcp://en0']}", 1)
	if err := prepare(t.TempDir(), []byte(profile)); err != nil {
		t.Fatal(err)
	}
	if prepared.DNS.NameServer[0].Addr != "223.5.5.5:53" || prepared.DNS.ProxyServerNameserver[0].Addr != "223.5.5.5:53" {
		t.Errorf("DNS: %+v", prepared.DNS)
	}
}
