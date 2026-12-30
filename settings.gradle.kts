plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "function-catalog"
include(
    "gemini-sdk",
    "ai-core",
    "repository-staging",
    "openai-sdk",
    "claude-sdk",
    "tavall-function-catalog-mcp-runtime",
    "tavall-cloud-contracts"
)
