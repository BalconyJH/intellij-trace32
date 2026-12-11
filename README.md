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

Native editing works offline. For external MCP clients, CLion can also expose tools from a separately installed `t32mcp` host.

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

For cross-file navigation, install `t32ls`. Under **Settings > Languages & Frameworks > CMM Scripts**, enable the server and choose its executable. [Installation and configuration](docs/lsp.md)

The same settings page lets you map `~~` and `~~~` to script directories for native path completion and navigation. Choose **Use project root** to resolve a prefix from the project root. `~~~~` always uses the current script directory.

## Using t32mcp with CLion's MCP Server

1. In **Settings > MCP Server**, enable the built-in server and configure your external client.
2. In its **t32mcp** child page, select **Expose t32mcp tools**, the installed executable, and a host configuration (`t32mcp.config.json`). Apply the settings. These choices are local to this IDE installation.
3. Restart CLion after changing the tool inventory, then reconnect the client. Under **MCP Server > Exposed Tools**, choose which `t32mcp_` tools clients can use.

The bridge starts the host over stdio with `--config` and uses the selected file's directory as the working directory. The host controls execution policy and which child tools are available. The separate `t32ls` language server stays under **Languages & Frameworks > CMM Scripts**.

### Editing t32mcp configuration

Open `t32mcp.config.json` (host composition), `t32mcp.repo.json` (repository manifest), or `t32mcp.target.json` (target capabilities) in the JSON editor for field completion and schema validation. The host example `t32mcp.config.example.json` is also recognized. Configuring t32ls is independent of editing these files.

The editor also recognizes custom host and manifest filenames by their top-level `schema` value, and `target.json` when it contains `per_support`. Relative paths inside a host composition use the t32mcp process working directory. The host checks manifest availability, plugin startup and tool-name collisions when it loads the configuration.

## Build and develop

Set `JAVA_HOME` to a full **JDK 25**. From the repository root, run `./gradlew :intellij-plugin:runIde` to open a CLion sandbox with the plugin installed. On Windows, use `.\gradlew.bat`. [Build, test, and package the plugin](docs/development.md#build-and-package)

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
