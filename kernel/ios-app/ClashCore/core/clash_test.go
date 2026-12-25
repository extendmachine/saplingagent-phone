package main

import (
	"net/netip"
	"strings"
	"testing"

	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/tunnel"
)

const example = `
mixed-port: 7890
allow-lan: true
external-controller: 0.0.0.0:9090
log-level: debug
dns: {enable: false}
tun: {enable: true, stack: system, auto-route: true, device: utun9}
proxies:
  - {name: A, type: ss, server: 192.0.2.1, port: 443, cipher: aes-128-gcm, password: x}
  - {name: B, type: trojan, server: example.com, port: 443, password: x}
proxy-groups:
  - {name: Choose, type: select, proxies: [A, B, Auto, DIRECT]}
  - {name: Auto, type: url-test, proxies: [A, B], url: "https://www.gstatic.com/generate_204", interval: 300}
rules:
  - GEOSITE,geolocation-!cn,Choose
  - GEOSITE,cn,DIRECT
  - GEOIP,CN,DIRECT
  - MATCH,Choose
`

func TestProfile(t *testing.T) {
	home := t.TempDir()
	if err := prepare(home, []byte(example)); err != nil {
		t.Fatal(err)
	}
	general, dns := prepared.General, prepared.DNS
	if general.MixedPort != 0 || general.AllowLan || prepared.Controller.ExternalController != "" {
		t.Error("the profile still opens ports")
	}
	if !dns.Enable || dns.EnhancedMode != constant.DNSFakeIP {
		t.Error("DNS is not answered by the core")
	}
	if tun := general.Tun; !tun.Enable || tun.AutoRoute || tun.Device != "" || len(tun.Inet6Address) != 1 ||
		len(tun.LoopbackAddress) != 1 || tun.LoopbackAddress[0] != netip.MustParseAddr(loopback) ||
		tun.Inet4Address[0].String() != "198.18.0.1/30" {
		t.Errorf("tun: %+v", tun)
	}
	general.Tun.Enable = false // Needs the extension.
	if err := run(0); err != nil {
		t.Fatal(err)
	}
	defer stop()
	if err := choose("Choose", "B"); err != nil {
		t.Fatal(err)
	}
	if choose("Auto", "A") == nil || choose("Choose", "C") == nil || choose("None", "A") == nil {
		t.Error("an impossible choice was accepted")
	}
	list := groups()
	if len(list) != 2 || list[0].Name != "Choose" || list[0].Now != "B" || !list[0].Selectable || list[1].Selectable || len(list[0].Nodes) != 4 {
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
		if err := prepare(t.TempDir(), []byte(profile)); err == nil || !strings.Contains(err.Error(), want) {
			t.Errorf("%q: %v", profile, err)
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
