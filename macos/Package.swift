// swift-tools-version: 5.10
import PackageDescription

let package = Package(
    name: "ApexDrive",
    platforms: [
        .macOS(.v13)
    ],
    products: [
        .library(
            name: "ApexDriveCore",
            targets: ["ApexDriveCore"]
        ),
        .executable(
            name: "ApexDriveDesktop",
            targets: ["ApexDriveDesktop"]
        )
    ],
    targets: [
        .target(
            name: "ApexDriveCore",
            path: ".",
            exclude: [
                "App",
                "Tests",
                "ApexDrive.xcodeproj",
                "Package.swift",
                "scripts",
                "build"
            ],
            sources: [
                "Core",
                "Adapters"
            ],
            linkerSettings: [
                .linkedFramework("AppKit"),
                .linkedFramework("ApplicationServices"),
                .linkedFramework("CoreGraphics"),
                .linkedFramework("CoreHID"),
                .linkedFramework("GameController"),
                .linkedFramework("IOKit"),
                .linkedFramework("Security")
            ]
        ),
        .executableTarget(
            name: "ApexDriveDesktop",
            dependencies: ["ApexDriveCore"],
            path: "App"
        ),
        .testTarget(
            name: "ApexDriveCoreTests",
            dependencies: ["ApexDriveCore"],
            path: "Tests/ApexDriveCoreTests"
        )
    ]
)
