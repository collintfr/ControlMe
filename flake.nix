{
  description = "ControlMe: JDK 21 and the Android SDK for building the app";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixpkgs-unstable";

  outputs = { self, nixpkgs }:
    let
      systems = [ "x86_64-linux" "x86_64-darwin" "aarch64-darwin" ];
      forAll = f: nixpkgs.lib.genAttrs systems (system: f (import nixpkgs {
        inherit system;
        # The Android SDK has its own license terms, so Nix calls it "unfree".
        config = { allowUnfree = true; android_sdk.accept_license = true; };
      }));
      buildToolsVersion = "35.0.0";
    in
    {
      devShells = forAll (pkgs:
        let
          android = pkgs.androidenv.composeAndroidPackages {
            platformVersions = [ "35" ];
            buildToolsVersions = [ buildToolsVersion ];
            includeEmulator = false;
            includeSystemImages = false;
            includeNDK = false;
          };
          sdk = "${android.androidsdk}/libexec/android-sdk";
        in
        {
          default = pkgs.mkShell {
            packages = [ pkgs.jdk21 android.androidsdk ];
            JAVA_HOME = pkgs.jdk21.home;
            ANDROID_HOME = sdk;
            ANDROID_SDK_ROOT = sdk;
            # Gradle downloads its own aapt2, which doesn't run on NixOS. Use the SDK's copy.
            GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${sdk}/build-tools/${buildToolsVersion}/aapt2";
            shellHook = ''
              # Gradle reads the SDK path from local.properties first.
              echo "sdk.dir=$ANDROID_HOME" > local.properties
            '';
          };
        });
    };
}
