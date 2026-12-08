// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "BottleSimulator",
    platforms: [.macOS(.v14)],
    targets: [
        .executableTarget(name: "BottleSimulator", path: "Sources"),
    ]
)
