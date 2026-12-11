# PRACTICE script editing for CLion

> [!IMPORTANT]
> BalconyJH maintains this unofficial community plugin independently of Lauterbach GmbH and JetBrains. Neither company sponsors or endorses the project.

Use the plugin to edit PRACTICE scripts (`.cmm` and `.cmmt`) for Lauterbach TRACE32® in CLion. It provides syntax highlighting, completion, navigation, and local refactoring. It also recognizes `.t32` startup configurations and provides JSON schema validation for t32mcp configuration files. For cross-file definitions and references, you can connect the plugin to [t32ls](https://github.com/xasc/t32-language-server).

The plugin targets CLion 2026.3 (IntelliJ Platform `263.*`). The project records the SDK builds it has tested. See the [compatibility guide](docs/compatibility.md) and [verification record](docs/verification.md).

## Features

| Feature | What you can do |
| --- | --- |
| Syntax highlighting | Read commands, functions, labels, comments, numbers, strings, and embedded `&name` / `&(name)` macros. |
| Contextual completion | Complete curated commands and functions, documented abbreviations, common options, visible macros, labels, and script paths. |
| Navigation | Jump to local declarations and static script paths, browse the file structure, search project symbols, and inspect script callers and callees. |
| Documentation | View quick documentation and parameter hints for curated command and function signatures. |
| Editing | Toggle line comments, fold blocks and comments, pair brackets and quotes, format indentation, and insert live templates. |
| Local refactoring | Find usages and rename resolvable symbols within a file, with collision and binding checks. |
| Diagnostics | Identify structural errors, duplicate labels, and unresolved local branch targets. |
| Optional LSP | Add definitions, references, and semantic highlighting through a separately installed `t32ls` server. |
| Startup configuration | Edit `config.t32` with section, option, comment and parameter highlighting. Use Ctrl+Space for common section names, keys and section variants, and Ctrl+/ to toggle a semicolon comment. |

The plugin completes commands from its own curated catalog, analyzes macros and script calls statically, and formats indentation. See [analysis limits](docs/compatibility.md#analysis-limits).

The current scope is editing and language analysis. Script execution, probe connections, target control, and debug-adapter support are tracked in the [roadmap](docs/roadmap.md).

## Install and try it

1. Download the `trace32-toolkit` artifact for your version tag. After the project's release checks pass, its workflow submits the same ZIP to JetBrains Marketplace for review. Use a branch or pull request build for a development version. [Tagged release runs](https://github.com/BalconyJH/intellij-trace32/actions/workflows/release.yml) · [Development builds](https://github.com/BalconyJH/intellij-trace32/actions/workflows/ci.yml)
2. Extract the downloaded artifact once and [verify the plugin ZIP's SHA-256](docs/releasing.md#install-or-roll-back). Keep the inner ZIP intact.
3. In CLion, open **Settings > Plugins > Install Plugin from Disk**, select `trace32-toolkit-<version>.zip`, and restart the IDE. The plugin appears as **Toolkit for Lauterbach TRACE32**.
4. Open [examples/editor-demo.cmm](examples/editor-demo.cmm) to explore completion, navigation, documentation, and refactoring.

For a local build, select the ZIP in `intellij-plugin/build/distributions/` directly. If an older development copy of this plugin is installed, remove it before installing the new one to avoid duplicate file associations.

Native editing features work immediately without a language server. Opening a script does not execute it.

For names such as `arm.t32` and `sim.t32`, the plugin reads the first 8 KiB and skips blank lines and comments. It recognizes the file if the first remaining line starts a known section or uses `$INCLUDE`. It uses blank lines to identify section boundaries and highlights lines beginning with `;` as comments. [Configuration file syntax in Lauterbach's installation guide](https://www2.lauterbach.com/pdf/installation.pdf#page=35)

### Editor shortcuts

These shortcuts use the default Windows keymap. Use **Find Action** for other keymaps.

| Action | Shortcut |
| --- | --- |
| Complete code or a script path | `Ctrl+Space` |
| Go to declaration | `Ctrl+B` |
| Quick documentation | `Ctrl+Q` |
| Parameter info | `Ctrl+P` |
| Find usages | `Alt+F7` |
| Rename | `Shift+F6` |
| Script call hierarchy | `Ctrl+Alt+H` |
| Toggle line comment | `Ctrl+/` |
| Reformat indentation | `Ctrl+Alt+L` |

Live templates: `cmmif`, `cmmifelse`, `cmmwhile`, `cmmrepeat`, `cmmsub`, and `cmmerror`.

Customize colors under **Settings > Editor > Color Scheme > CMM Scripts**.

## Optional language server

The plugin includes the LSP integration code. The `t32ls` executable is installed separately, and LSP is disabled by default for new projects.

On Windows, run the installer from the repository root to download and verify the pinned server release:

```powershell
.\tools\t32ls-install.ps1
```

Then open **Settings > Languages & Frameworks > CMM Scripts**:

1. Enable the language server.
2. Select the executable path reported by the installer. Set **Protocol trace** to `messages` or `verbose` when diagnosing the server.
3. Optionally set the system (`~~`) and temporary (`~~~`) directories. Choose **Use project root** for the current project, enter a relative path such as `scripts`, or browse to a directory.
4. Apply the settings and open a script.

`~~~~` resolves to the current script directory. Directory settings also support native path completion and navigation when LSP is disabled.

See [LSP setup and troubleshooting](docs/lsp.md) for capabilities, protocol checks, and configuration details. The language server analyzes scripts; it does not provide debugger or target-control functionality.

## Editing t32mcp configuration

Open `t32mcp.config.json` (host composition), `t32mcp.repo.json` (repository manifest), or `t32mcp.target.json` (target capabilities) in the JSON editor for field completion and schema validation. The host example `t32mcp.config.example.json` is also recognized. Configuring t32ls is independent of editing these files.

The editor also recognizes custom host and manifest filenames by their top-level `schema` value, and `target.json` when it contains `per_support`. Relative paths inside a host composition use the t32mcp process working directory. The host checks manifest availability, plugin startup and tool-name collisions when it loads the configuration.

## Build and develop

Set `JAVA_HOME` to a full **JDK 25** and open the repository root as a Gradle project. The checked-in Gradle Wrapper downloads the pinned build tools and configured CLion SDK.

Run tests, package the plugin, and verify API compatibility:

```shell
./gradlew :practice-core:test :intellij-plugin:check
./gradlew :intellij-plugin:buildPlugin
./gradlew :intellij-plugin:verifyPlugin
```

In Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`. The plugin ZIP is generated under `intellij-plugin/build/distributions/`.

Launch a separate CLion development sandbox with the plugin installed:

```shell
./gradlew :intellij-plugin:runIde
```

The project has two modules: `practice-core` contains the IDE-independent scanner, semantic model, and catalog; `intellij-plugin` contains editor integration, settings, and LSP support.

CI runs core tests on Linux and Windows, plugin tests on Windows, real `t32ls` protocol checks, Plugin Verifier, and repository and archive checks. See the [development guide](docs/development.md) for local SDK configuration, test commands, and manual IDE acceptance checks.

## Documentation

| Guide | Contents |
| --- | --- |
| [Compatibility](docs/compatibility.md) | Plugin build target and analysis limits |
| [Language server](docs/lsp.md) | Installation, settings, capabilities, and troubleshooting |
| [Development](docs/development.md) | Builds, tests, sandbox setup, and verification |
| [Architecture](docs/architecture.md) | Language model and IDE integration |
| [Project structure](docs/project-structure.md) | Module layout and upstream references |
| [Verification record](docs/verification.md) | Recorded checks and their scope |
| [Release process](docs/releasing.md) | Versioning, packaging, and publication |
| [Roadmap](docs/roadmap.md) / [Changelog](CHANGELOG.md) | Planned work and release history |

See [Contributing](CONTRIBUTING.md) for contribution guidelines and [Security](SECURITY.md) for reporting vulnerabilities.

## License and trademarks

Licensed under the [MIT License](LICENSE).

TRACE32® is a registered trademark of Lauterbach GmbH.

See [third-party and trademark notices](THIRD_PARTY_NOTICES.md) for attribution and external software licenses.
