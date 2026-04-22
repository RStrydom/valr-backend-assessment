{
  description = "Valr Backend Assesment";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs =
    { self, nixpkgs }:
    let
      system = "x86_64-linux"; # or "aarch64-linux", "aarch64-darwin", etc.
      pkgs = nixpkgs.legacyPackages.${system};
    in
    {
      packages.${system}.default = pkgs.callPackage ./package.nix { };

      devShells.${system}.default = pkgs.mkShell {
        packages = [
          (pkgs.gradle.override { java = pkgs.jdk17; })
          pkgs.jdk17
          pkgs.kotlin
        ];

        JAVA_HOME = "${pkgs.jdk17}";

        shellHook = ''
          echo ""
          echo "Kotlin development environment"
          echo "Java version: $(java --version | head -n1)"
          echo "Kotlin version: $(kotlin -version)"
          echo "Gradle version: $(gradle --version | sed -n 's/^Gradle //p')"
          echo ""
          echo "Commands"
          echo "gradle run"
          echo "gradle test"
          echo "gradle test -t --info --rerun-tasks  --console=rich"
          echo "gradle build"
          echo "gradle clean"
          echo "nix build .#default"
          echo ""
        '';

      };
    };
}
