# Reproducibility & Recreation Runbook Template

Use this template to document the complete, step-by-step instructions for future engineers to reproduce the project and verify all results.

---

## 1. Environment & Prerequisite Matrix

| Dependency / Tool | Required Version | Verification Command | Installation / Setup Note |
| :--- | :--- | :--- | :--- |
| **Operating System** | Windows 10/11, macOS 13+, or Ubuntu 22.04+ | `[Environment]::OSVersion` / `uname -a` | Tested across x86_64 and Apple Silicon |
| **Java Development Kit (JDK)** | OpenJDK 21 LTS (Temurin / Corretto) | `java -version` | Ensure `JAVA_HOME` points to JDK 21 root |
| **Gradle Build Tool** | 8.10+ (via bundled Gradle Wrapper) | `./gradlew --version` | Do not use system Gradle; use `./gradlew` |
| **Node.js Runtime** | Node.js v20.x or v22.x LTS | `node --version` | Required for Compact CLI toolchain |
| **Compact Compiler CLI** | `@midnight-ntwrk/compactc` v0.20+ | `compactc --version` | Managed automatically or via npm |
| **Git Version Control** | Git 2.40+ | `git --version` | Configure `git config core.autocrlf false` |

---

## 2. Step-by-Step System Recreation Runbook

### Step 1: Repository Clone & Workspace Initialization
```bash
git clone https://github.com/Vinay2080/midnight-compact-plugin.git
cd midnight-compact-plugin
```

### Step 2: Environment Health Check
```bash
# Verify Java version
java -version

# Ensure Gradle wrapper has execute permissions (macOS/Linux)
chmod +x ./gradlew

# Verify Gradle wrapper initialization
./gradlew --version
```

### Step 3: Clean Build & Compilation
```bash
# Execute headless build without running test suite
./gradlew clean build -x test
```

### Step 4: Full Automated Test Suite Execution
```bash
# Run all unit, integration, and parser test suites (700+ tests)
./gradlew test
```

### Step 5: Code Quality & Architectural Boundary Verification
```bash
# Run Checkstyle static inspections
./gradlew checkstyleMain

# Run ArchUnit architecture rules
./gradlew test --tests "*ArchitectureTest*"
```

### Step 6: Launching the Development Sandbox IDE
```bash
# Launch an isolated IntelliJ IDEA instance with the plugin installed
./gradlew runIde
```

---

## 3. Step-by-Step Functional Verification in Sandbox

1. In the launched sandbox IntelliJ instance, select **New Project** $\to$ **Empty Project**.
2. Create a new file with the `.compact` extension: `Counter.compact`.
3. Paste the following minimal Midnight Compact smart contract:
   ```compact
   pragma language_version >= 0.20.0;

   export contract Counter {
       ledger count: Counter;
       
       constructor() {
           count.increment(1);
       }
       
       export circuit increment(delta: Uint<32>): [] {
           count.increment(delta);
       }
   }
   ```
4. Observe **Syntax Highlighting** and **PSI Structure Tree**.
5. Open the **Compact Compiler Tool Window** from the right tool strip.
6. Verify installed compiler versions or install the latest supported version via the dropdown.
7. Trigger **Compile**: Verify asynchronous compilation logging and output artifact generation in `build/compact/`.

---

## 4. Known Pitfalls & Troubleshooting Matrix

| Symptom / Error | Root Cause | Verified Resolution |
| :--- | :--- | :--- |
| `Unsupported class file major version 66` | Gradle running on unsupported JVM (e.g., JDK 22 before Gradle 8.8) | Point `JAVA_HOME` to JDK 21 and run `./gradlew --stop` |
| `Gradle daemon locked by another process` | Zombie Gradle daemon holding locks | Run `./gradlew --stop` or kill background Java processes |
| `Read access is allowed from inside read-action only` | Background thread accessing PSI without ReadAction | Wrap PSI access in `ApplicationManager.getApplication().runReadAction(...)` |
| `compactc: command not found` on Windows | Toolchain executable path not registered | Add compiler install path to system PATH or configure explicitly in Tool Window |
| Windows CRLF checkout breaks parser tests | Git changed LF in test data fixtures to CRLF | Run `git config core.autocrlf false` and `git checkout -- .` |
