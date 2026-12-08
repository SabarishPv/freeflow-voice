import AppKit

let args = CommandLine.arguments
if let i = args.firstIndex(of: "--selftest") {
    let rest = Array(args[(i + 1)...])
    Task {
        let code = await Pipeline.selfTest(args: rest)
        exit(code)
    }
    RunLoop.main.run()
}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.accessory) // menu-bar only, no Dock icon
app.run()
