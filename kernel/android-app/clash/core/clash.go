// The Clash core of the Android app's own VPN (ClashVpnService). It keeps the user's proxies, groups,
// rules and DNS servers and replaces what belongs to the computer or phone the profile was made for.
package main

import (
	"context"
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"errors"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/metacubex/mihomo/adapter/outboundgroup"
	"github.com/metacubex/mihomo/component/iface"
	"github.com/metacubex/mihomo/component/process"
	"github.com/metacubex/mihomo/component/profile/cachefile"
	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/config"
	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/hub/executor"
	"github.com/metacubex/mihomo/listener"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
	"github.com/metacubex/mihomo/tunnel/statistic"
)

// build.sh downloads these lists of addresses and sites for GEOIP and GEOSITE rules. They are part
// of the app because a phone that needs a proxy often cannot download them without one.
var (
	//go:embed geo/geoip.metadb
	geoIP []byte
	//go:embed geo/geosite.dat
	geoSite []byte
)

const (
	testURL     = "https://www.gstatic.com/generate_204"
	fakeIPRange = "198.18.0.1/16" // ClashVpnService.java uses the same addresses.
	tunAddress6 = "fdfe:dcba:9876::1/126"
)

var (
	prepared   *config.Config
	groupNames []string
)

func prepare(home string, profile []byte) error {
	constant.SetHomeDir(home)
	for name, data := range map[string][]byte{"geoip.metadb": geoIP, "geosite.dat": geoSite} {
		if err := install(filepath.Join(home, name), data); err != nil {
			return err
		}
	}
	raw, err := config.UnmarshalRawConfig(profile)
	if err != nil {
		return err
	}
	if len(raw.Proxy)+len(raw.ProxyProvider) == 0 {
		return errors.New("the profile has no proxies")
	}
	adapt(raw)
	var names []string // In the profile's order; parsing sorts the groups.
	for _, group := range raw.ProxyGroup {
		if name, ok := group["name"].(string); ok {
			names = append(names, name)
		}
	}
	parsed, err := config.ParseRawConfig(raw)
	if err != nil {
		return err
	}
	// Always, also without IPv6 in the profile: IPv6 traffic would otherwise pass by the proxy.
	parsed.General.Tun.Inet6Address = []netip.Prefix{netip.MustParsePrefix(tunAddress6)}
	prepared, groupNames = parsed, names
	return nil
}

func adapt(raw *config.RawConfig) {
	raw.Port, raw.SocksPort, raw.MixedPort, raw.RedirPort, raw.TProxyPort = 0, 0, 0, 0, 0
	raw.ShadowSocksConfig, raw.VmessConfig, raw.TuicServer.Enable = "", "", false
	raw.Listeners, raw.Tunnels, raw.AllowLan = nil, nil, false
	raw.ExternalController, raw.ExternalControllerTLS, raw.ExternalControllerUnix, raw.ExternalControllerPipe = "", "", "", ""
	raw.ExternalUI, raw.ExternalUIURL, raw.ExternalDohServer = "", "", ""
	raw.Interface, raw.RoutingMark, raw.IPTables.Enable, raw.NTP.Enable = "", 0, false, false
	raw.FindProcessMode = process.FindProcessOff
	raw.LogLevel = log.WARNING
	raw.GeodataMode, raw.GeodataLoader, raw.GeositeMatcher, raw.GeoAutoUpdate = false, "memconservative", "succinct", false
	raw.Profile.StoreSelected = true

	raw.DNS.Listen = ""
	raw.DNS.FakeIPRange = fakeIPRange
	if !raw.DNS.Enable {
		raw.DNS.Enable = true
		raw.DNS.EnhancedMode = constant.DNSFakeIP
	}
	// Android does not let an app read the network's own DNS servers in a way the core knows.
	for _, servers := range []*[]string{&raw.DNS.NameServer, &raw.DNS.Fallback, &raw.DNS.DefaultNameserver, &raw.DNS.ProxyServerNameserver, &raw.DNS.DirectNameServer} {
		for i, server := range *servers {
			if server == "system" || strings.HasPrefix(server, "system://") || strings.HasPrefix(server, "dhcp://") {
				(*servers)[i] = "223.5.5.5"
			}
		}
	}

	tun := config.DefaultRawConfig().Tun
	tun.Enable = true
	tun.AutoRoute, tun.AutoDetectInterface = false, false // Android's VpnService does both.
	tun.DNSHijack = []string{"any:53", "tcp://any:53"}
	tun.MTU = 1500
	raw.Tun = tun
}

// install writes a list once per version of it.
func install(path string, data []byte) error {
	sum := sha256.Sum256(data)
	version := hex.EncodeToString(sum[:])
	if old, err := os.ReadFile(path + ".version"); err == nil && string(old) == version {
		if _, err := os.Stat(path); err == nil {
			return nil
		}
	}
	if err := os.WriteFile(path, data, 0o600); err != nil {
		return err
	}
	return os.WriteFile(path+".version", []byte(version), 0o600)
}

func run(descriptor int) error {
	if prepared == nil {
		return errors.New("no profile was prepared")
	}
	prepared.General.Tun.FileDescriptor = descriptor
	executor.ApplyConfig(prepared, true)
	prepared = nil
	if descriptor > 0 && !listener.GetTunConf().Enable {
		return errors.New("the core could not use the VPN interface")
	}
	return nil
}

func stop() { executor.Shutdown() }

// networkChanged drops connections that belong to the network the phone has left.
func networkChanged() {
	iface.FlushCache()
	resolver.ResetConnection()
	statistic.DefaultManager.Range(func(connection statistic.Tracker) bool {
		_ = connection.Close()
		return true
	})
}

type node struct {
	Name  string `json:"name"`
	Delay uint16 `json:"delay"` // milliseconds, 0 if unknown
}

type group struct {
	Name       string `json:"name"`
	Now        string `json:"now"`
	Selectable bool   `json:"selectable"`
	Nodes      []node `json:"nodes"`
}

func find(name string) (constant.Proxy, outboundgroup.ProxyGroup, error) {
	if proxy, ok := tunnel.Proxies()[name]; ok {
		if found, ok := proxy.Adapter().(outboundgroup.ProxyGroup); ok {
			return proxy, found, nil
		}
	}
	return nil, nil, errors.New("there is no such group")
}

func groups() []group {
	list := []group{}
	for _, name := range groupNames {
		proxy, found, err := find(name)
		if err != nil || found.Hidden() {
			continue
		}
		item := group{Name: name, Now: found.Now(), Selectable: proxy.Type() == constant.Selector, Nodes: []node{}}
		for _, member := range found.Proxies() {
			delay := member.LastDelayForTestUrl(testURL)
			if delay == 0xffff {
				delay = 0
			}
			item.Nodes = append(item.Nodes, node{member.Name(), delay})
		}
		list = append(list, item)
	}
	return list
}

func choose(name, member string) error {
	proxy, found, err := find(name)
	if err != nil {
		return err
	}
	selector, ok := found.(outboundgroup.SelectAble)
	if !ok || proxy.Type() != constant.Selector {
		return errors.New("this group chooses by itself")
	}
	if err := selector.Set(member); err != nil {
		return err
	}
	cachefile.Cache().SetSelected(name, member)
	return nil
}

func test(name string) error {
	_, found, err := find(name)
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 8*time.Second)
	defer cancel()
	_, err = found.URLTest(ctx, testURL, nil)
	return err
}
