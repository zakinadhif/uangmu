const { withProjectBuildGradle } = require("expo/config-plugins");

const SENTINEL = "// uangmu:short-cxx-staging-dir";
const ANCHOR = 'apply plugin: "expo-root-project"';

const SHORT_CXX_SNIPPET = `${SENTINEL}
subprojects { sub ->
  ["com.android.library", "com.android.application"].each { pluginId ->
    sub.plugins.withId(pluginId) {
      def ac = sub.extensions.findByName("androidComponents")
      if (ac != null) {
        ac.finalizeDsl { ext ->
          if (sub.name == "app" || ext.externalNativeBuild?.cmake?.path != null) {
            ext.externalNativeBuild.cmake.version = "3.31.6"
            ext.externalNativeBuild.cmake.buildStagingDirectory = new File(rootProject.projectDir, ".cxx-stage/\${sub.name}")
          }
        }
      }
    }
  }
}
`;

/**
 * Pins Android SDK CMake 3.31.6 (Ninja 1.12+, Windows long-path aware) and keeps
 * CMake staging out of deep pnpm `.pnpm/` paths for `:app` and native libraries.
 */
module.exports = function withShortCxxStagingDir(config) {
  return withProjectBuildGradle(config, (modConfig) => {
    if (modConfig.modResults.language !== "groovy") {
      return modConfig;
    }
    if (modConfig.modResults.contents.includes(SENTINEL)) {
      return modConfig;
    }
    if (modConfig.modResults.contents.includes(ANCHOR)) {
      modConfig.modResults.contents = modConfig.modResults.contents.replace(
        ANCHOR,
        `${SHORT_CXX_SNIPPET}\n${ANCHOR}`
      );
    } else {
      modConfig.modResults.contents = `${modConfig.modResults.contents.trimEnd()}\n\n${SHORT_CXX_SNIPPET}`;
    }
    return modConfig;
  });
};
