import XCTest

enum KnownApps {
    static let all: [(name: String, id: String)] = [
        ("Safari", "com.apple.mobilesafari"), ("Settings", "com.apple.Preferences"), ("Messages", "com.apple.MobileSMS"),
        ("Phone", "com.apple.mobilephone"), ("Camera", "com.apple.camera"), ("Photos", "com.apple.mobileslideshow"),
        ("Maps", "com.apple.Maps"), ("Calendar", "com.apple.mobilecal"), ("Reminders", "com.apple.reminders"),
        ("Notes", "com.apple.mobilenotes"), ("Mail", "com.apple.mobilemail"), ("Clock", "com.apple.mobiletimer"),
        ("Weather", "com.apple.weather"), ("Calculator", "com.apple.calculator"), ("Files", "com.apple.DocumentsApp"),
        ("Music", "com.apple.Music"), ("App Store", "com.apple.AppStore"), ("Health", "com.apple.Health"),
        ("Shortcuts", "com.apple.shortcuts"), ("Contacts", "com.apple.MobileAddressBook"),
        ("WeChat 微信", "com.tencent.xin"), ("QQ", "com.tencent.mqq"), ("Alipay 支付宝", "com.alipay.iphoneclient"),
        ("Taobao 淘宝", "com.taobao.taobao4iphone"), ("JD 京东", "com.360buy.jdmobile"), ("Meituan 美团", "com.meituan.imeituan"),
        ("Xiaohongshu 小红书", "com.xingin.discover"), ("Douyin 抖音", "com.ss.iphone.ugc.Aweme"), ("Weibo 微博", "com.sina.weibo"),
        ("Bilibili 哔哩哔哩", "tv.danmaku.bilianime"), ("Amap 高德地图", "com.autonavi.amap"), ("NetEase Music 网易云音乐", "com.netease.cloudmusic"),
        ("Chrome", "com.google.chrome.ios"), ("YouTube", "com.google.ios.youtube"), ("WhatsApp", "net.whatsapp.WhatsApp"),
        ("Telegram", "ph.telegra.Telegraph"), ("Instagram", "com.burbn.instagram"), ("X", "com.atebits.Tweetie2"),
    ]
}

/// XCTest interfaces that are not public API. Each one is looked up before use, so when Apple
/// changes them the callers fall back to public calls instead of crashing.
enum PrivateXCTest {
    /// Bundle IDs of the apps in front, without having to ask about every known app.
    static func activeBundleIDs() -> [String] {
        let device = XCUIDevice.shared as NSObject
        guard let reader = object(device, "accessibilityInterface"), let elements = object(reader, "activeApplications") as? [NSObject],
              let monitor = object(device, "applicationMonitor") else { return [] }
        let find = NSSelectorFromString("monitoredApplicationWithProcessIdentifier:")
        guard monitor.responds(to: find) else { return [] }
        typealias Find = @convention(c) (NSObject, Selector, Int32) -> Unmanaged<NSObject>?
        let call = unsafeBitCast(monitor.method(for: find), to: Find.self)
        return elements.compactMap { element in
            guard element.responds(to: NSSelectorFromString("processIdentifier")), let pid = element.value(forKey: "processIdentifier") as? Int32,
                  let process = call(monitor, find, pid)?.takeUnretainedValue() else { return nil }
            return object(process, "bundleID") as? String
        }
    }

    /// Stops XCUITest from waiting until an app has no animations or timers left. Many apps never
    /// reach that state and each action would take a minute.
    static func skipIdleWaiting() {
        let selector = NSSelectorFromString("waitForQuiescenceIncludingAnimationsIdle:isPreEvent:")
        guard let type = NSClassFromString("XCUIApplicationProcess"), let method = class_getInstanceMethod(type, selector),
              let encoding = method_getTypeEncoding(method), String(cString: encoding).hasPrefix("v") else { return }
        let block: @convention(block) (NSObject, Bool, Bool) -> Void = { _, _, _ in Thread.sleep(forTimeInterval: 0.3) }
        method_setImplementation(method, imp_implementationWithBlock(block))
    }

    /// Limits how long opening an app may take. Without this a missing app blocks for minutes.
    static func limitLaunch(seconds: Double) {
        guard let symbol = dlsym(UnsafeMutableRawPointer(bitPattern: -2), "_XCTSetApplicationStateTimeout") else { return }
        unsafeBitCast(symbol, to: (@convention(c) (Double) -> Void).self)(seconds)
    }

    private static func object(_ target: NSObject, _ name: String) -> NSObject? {
        let selector = NSSelectorFromString(name)
        return target.responds(to: selector) ? target.perform(selector)?.takeUnretainedValue() as? NSObject : nil
    }
}
