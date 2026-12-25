import XCTest

/// Drives the block probe page. Never merged. Results go to /tmp/blocks-probe on the Mac:
/// log.txt (geometry, one line per change, "STEP" lines name what the test just did), *.png and *-tree.txt.
final class Compose_Rich_EditorUITests: XCTestCase {
    let dir = "/tmp/blocks-probe"
    var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = true
        XCUIDevice.shared.orientation = .portrait
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
    }

    func open(_ name: String, _ args: String) {
        app = XCUIApplication()
        app.launchArguments = ["-probe", "probe=1&" + args]
        step("== \(name) \(args)")
        app.launch()
        sleep(3)
        shot(name)
    }

    func step(_ text: String) {
        usleep(700_000)
        let line = "STEP \(text)\n"
        if let h = FileHandle(forWritingAtPath: dir + "/log.txt") {
            h.seekToEndOfFile(); h.write(line.data(using: .utf8)!); h.closeFile()
        } else { try? line.write(toFile: dir + "/log.txt", atomically: false, encoding: .utf8) }
    }

    func shot(_ name: String) {
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "\(dir)/\(name).png"))
    }

    func tree(_ name: String) {
        try? app.debugDescription.write(toFile: "\(dir)/\(name)-tree.txt", atomically: true, encoding: .utf8)
    }

    /// The last geometry line the page wrote.
    func last() -> String {
        let all = (try? String(contentsOfFile: dir + "/log.txt", encoding: .utf8)) ?? ""
        return all.split(separator: "\n").last { $0.hasPrefix("PROBE sel") }.map(String.init) ?? ""
    }

    /// Center in points of the first shown box, from the page's own numbers.
    func box(_ key: String = "box100") -> CGPoint {
        let line = last()
        guard let r = line.range(of: key + "(") else { return .zero }
        var n: [String: Double] = [:]
        for part in line[r.upperBound...].prefix(while: { $0 != ")" }).split(separator: " ") {
            let kv = part.split(separator: "="); if kv.count == 2 { n[String(kv[0])] = Double(kv[1]) }
        }
        return CGPoint(x: 16 + (n["x"] ?? 0) + (n["w"] ?? 0) / 2, y: (n["y"] ?? 0) + (n["h"] ?? 0) / 2)
    }

    func at(_ p: CGPoint) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: p.x, dy: p.y))
    }

    func run(_ name: String, _ args: String) {
        open(name, args)
        tree(name)
        let b = box()
        let top = b.y - 50 - 20 // the line above the first box
        at(CGPoint(x: 200, y: top)).tap(); step("tap the line above the box"); shot(name + "-focus")
        app.typeText("xyz"); step("typed xyz")
        app.typeText("\n\n"); step("typed two Enters"); shot(name + "-typed")
        app.typeText(XCUIKeyboardKey.delete.rawValue + XCUIKeyboardKey.delete.rawValue); step("deleted them")
        let c = box()
        at(c).tap(); step("tap the box (should count, not move the caret)")
        at(CGPoint(x: args.contains("rtl") ? 30 : 380, y: c.y)).tap(); step("tap beside the box, in its line"); shot(name + "-beside")
        app.typeText("q"); step("typed q beside the box"); shot(name + "-typed-beside")
        app.typeText(XCUIKeyboardKey.delete.rawValue); step("delete 1")
        app.typeText(XCUIKeyboardKey.delete.rawValue); step("delete 2")
        app.typeText(XCUIKeyboardKey.delete.rawValue); step("delete 3"); shot(name + "-deleted")
    }

    func testLtr() { run("ltr", "") }
    func testRtl() { run("rtl", "rtl=1&lang=ar") }
    func testFont2() { run("font2", "font=2") }
    func testFont2Rtl() { run("font2-rtl", "rtl=1&lang=ar&font=2") }

    func testSelection() {
        open("selection", "")
        let b = box()
        let above = at(CGPoint(x: 60, y: b.y - 70))
        above.doubleTap(); step("double tap a word above the box"); shot("selection-word"); tree("selection-word")
        // The end handle is under the end of the word. The page prints the caret of the selection end.
        let line = last()
        if let r = line.range(of: "caret=(") {
            let n = line[r.upperBound...].prefix(while: { $0 != ")" }).split(separator: ",").compactMap { Double($0.replacingOccurrences(of: "h=", with: "")) }
            if n.count == 3 {
                let handle = at(CGPoint(x: n[0], y: n[1] + n[2] + 5))
                handle.press(forDuration: 0.3, thenDragTo: at(CGPoint(x: 200, y: b.y + 10)), withVelocity: .slow, thenHoldForDuration: 0.5)
                step("end handle dragged onto the box"); shot("selection-on-box")
            }
        }
        above.doubleTap(); step("double tap again")
        let l2 = last()
        if let r = l2.range(of: "caret=(") {
            let n = l2[r.upperBound...].prefix(while: { $0 != ")" }).split(separator: ",").compactMap { Double($0.replacingOccurrences(of: "h=", with: "")) }
            if n.count == 3 {
                at(CGPoint(x: n[0], y: n[1] + n[2] + 5)).press(forDuration: 0.3, thenDragTo: at(CGPoint(x: 120, y: b.y + 75)), withVelocity: .slow, thenHoldForDuration: 0.5)
                step("end handle dragged over the box to the text below"); shot("selection-over-box")
            }
        }
        at(CGPoint(x: 100, y: b.y)).press(forDuration: 1.2); step("long press on the box"); shot("selection-long-press-box")
        at(CGPoint(x: 100, y: b.y + 65)).press(forDuration: 1.2); step("long press on text below the box"); shot("selection-long-press-text")
    }

    func testFieldInBlock() {
        open("field", "")
        let field = app.descendants(matching: .any)["Field in a block"].firstMatch
        step("field exists: \(field.exists) hittable: \(field.exists && field.isHittable)")
        if field.exists { field.tap(); step("tap the field"); app.typeText("hello"); step("typed hello in the field"); shot("field-typed") }
    }

    /// What a Japanese keyboard does, see runMarkedTextCommands in main.ios.kt.
    func testComposing() {
        for fix in ["1", "0"] {
            for place in ["above", "beside"] {
                open("ime-\(place)-fix\(fix)", "fix=" + fix)
                let b = box()
                at(CGPoint(x: 380, y: place == "above" ? b.y - 70 : b.y)).tap(); step("caret " + place)
                for (i, c) in ["mark n", "mark ni", "mark に", "mark にほ", "mark 日本", "commit"].enumerated() {
                    try? "\(place)\(fix)\(i) \(c)".write(toFile: dir + "/ime", atomically: true, encoding: .utf8)
                    step(c)
                }
                shot("ime-\(place)-fix\(fix)-end")
            }
        }
    }

    func testScroll() {
        for mode in ["editor", "page"] {
            open("scroll-" + mode, "count=20&scroll=" + mode)
            for i in 0..<3 { app.swipeUp(velocity: .fast); step("swipe \(i)") }
            shot("scroll-\(mode)-after"); tree("scroll-" + mode)
            let mid = at(CGPoint(x: 100, y: 400)); mid.tap(); step("tap after the scroll"); shot("scroll-\(mode)-keyboard")
        }
        open("frames", "count=20&auto=1"); sleep(12); step("frames done")
    }

    @available(iOS 17.0, *)
    func testAudit() throws {
        open("audit", "")
        var found = ""
        try app.performAccessibilityAudit { issue in found += "\(issue.compactDescription) | \(issue.element?.debugDescription.prefix(200) ?? "-")\n"; return true }
        try found.write(toFile: dir + "/audit.txt", atomically: true, encoding: .utf8)
        // Every element in the order VoiceOver gets it, as far as XCTest shows it.
        let all = app.descendants(matching: .any).allElementsBoundByIndex.map { "\($0.elementType.rawValue) label=\($0.label) value=\($0.value ?? "-") frame=\($0.frame)" }
        try all.joined(separator: "\n").write(toFile: dir + "/elements.txt", atomically: true, encoding: .utf8)
    }
}
