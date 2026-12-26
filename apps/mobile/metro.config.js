const path = require("node:path");
const { getDefaultConfig } = require("expo/metro-config");

const projectRoot = __dirname;
const monorepoRoot = path.resolve(projectRoot, "../..");

const config = getDefaultConfig(projectRoot);

// Allow Metro to resolve workspace packages (e.g., @uangmu/shared)
config.watchFolders = [monorepoRoot];
config.resolver.nodeModulesPaths = [
  path.resolve(projectRoot, "node_modules"),
  path.resolve(monorepoRoot, "node_modules"),
];
config.resolver.unstable_enableSymlinks = true;
config.resolver.unstable_enablePackageExports = true;

// Prevent Metro from crawling the Cloudflare worker workspace
const workerWorkspaceBlockRe = /[\\/]apps[\\/]worker[\\/].*/;
const existingBlockList = config.resolver.blockList;
if (Array.isArray(existingBlockList)) {
  config.resolver.blockList = [...existingBlockList, workerWorkspaceBlockRe];
} else if (existingBlockList) {
  config.resolver.blockList = [existingBlockList, workerWorkspaceBlockRe];
} else {
  config.resolver.blockList = [workerWorkspaceBlockRe];
}

module.exports = config;
