{ stdenv, lib, gradle_8, jdk17, makeWrapper, }:
let
  # Pin Gradle's runtime JVM to JDK 17 to match the project's stated requirement.
  gradle = gradle_8.override { java = jdk17; };

  self = stdenv.mkDerivation (finalAttrs: {
    pname =
      "crypto-fiat-payment-service"; # replace with rootProject.name from settings.gradle.kts
    version = "0.1.0";

    src = lib.fileset.toSource {
      root = ./.;
      fileset = lib.fileset.unions [
        ./build.gradle.kts
        ./settings.gradle.kts
        ./gradlew
        ./gradle
        ./src
      ];
    };

    nativeBuildInputs = [ gradle makeWrapper ];

    mitmCache = gradle.fetchDeps {
      pkg = self;
      data = ./deps.json;
    };

    gradleBuildTask = "installDist";
    doCheck = true;

    installPhase = ''
      runHook preInstall

      mkdir -p $out
      cp -r build/install/*/. $out/

      for script in $out/bin/*; do
        case "$script" in *.bat) continue ;; esac
        wrapProgram "$script" --set JAVA_HOME ${jdk17}
      done

      runHook postInstall
    '';

    meta = {
      description = "Exchange service";
      mainProgram = finalAttrs.pname;
      platforms = lib.platforms.unix;
    };
  });
in self
