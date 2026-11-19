# FileSense Implementation Plan

> Execute inline with superpowers:executing-plans. The user requested immediate implementation from the supplied specification.

**Goal:** Build and verify an offline Windows Java Swing file explanation and classification application, scoped to generated practice data.

**Architecture:** Swing views delegate all changes to a synchronized application service. A shared fail-closed path policy, immutable fingerprints, atomic persistence and two-phase trash service enforce the file boundary. Rules and optional neural semantic retrieval are independent.

**Tech Stack:** Existing OpenJDK 21.0.8, Java 17 compatible source, Swing, JNA for Windows reparse-point inspection, ONNX Runtime Java, MiniLM ONNX embeddings.

**Spec:** docs/FileSense-spec.md (user supplied implementation requirements).

## Global Constraints
- Java source and comments in English; Korean strings in UTF-8 resource files.
- Only project-local data/workspace files; no recursive or permanent deletion.
- Runtime offline; include redistributable dependencies and model licenses.
- Never let semantic similarity alter protection or deletion approval.
- Keep settings, classification, assessment and operation status distinct.

## Review Focus
- Junctions and ancestor replacement: reject before listing, hashing and immediately before trash.
- Approval replay and changed content: bind approval to immutable fingerprints and consume once.
- Damaged persistence: read-only safe state, explicit recovery, no silent protection loss.
- Sorted/filtered selection: transfer stable relative paths, never row indices.
- Stale background results: generation tokens and fingerprint-keyed caches.

### Task 1: Safe file and state services
Files: src/filesense/{PathPolicy,Fingerprint,StateStore,FileService,DeleteService}.java; test/filesense/CoreTest.java.
Interfaces: PathPolicy.resolve(String), Fingerprint.capture(PathPolicy,String), FileService.classify(Collection<String>,Category,boolean), DeleteService.preflight(), DeleteService.execute(Approval).
- [x] Write and run failing tests for boundary, protection, queue, persistence, change detection, cancellation, failed trash and one-use approvals.
- [x] Implement services, run core suite, record results.

### Task 2: Rules and Swing workflow
Files: src/filesense/{Messages,Dictionary,RiskEngine,MainFrame,FileTableModel,DropZonePanel,SettingsDialog,App}.java; resources/filesense/*; test/filesense/UiTest.java.
- [x] Test rule conservatism and sorted/filtered multi-selection before implementation.
- [x] Implement setup, navigation, table, details/hover, internal drag/drop, queue confirmation, history and settings.
- [ ] Verify entire GUI workflow on generated files. Initial setup observed; user stopped Computer Use with Escape. EDT/background separation and service workflow verified by automated tests.

### Task 3: Actual neural retrieval
Files: src/filesense/{SemanticAnalyzer,OnnxSemanticAnalyzer,WordPieceTokenizer}.java; models/*; test/filesense/SemanticTest.java.
- [x] Test WordPiece inputs, meaningful-input rejection, missing model fallback and measured retrieval cases.
- [x] Package pinned quantized MiniLM, tokenizer, runtime and licenses; implement masked mean pooling and L2 normalization.
- [x] Measure top candidates, score/margin adoption and CPU time; preserve rule decisions on model failure.

### Task 4: Package and audit
Files: README.md, docs/VERIFICATION.md, docs/IMPLEMENTATION.md, build.ps1, run.cmd, run.ps1, .project, .classpath, FileSense.launch, dist/FileSense.jar.
- [x] Run all automated tests, actual Windows trash test on self-created file, moved-folder JVM-network-denied startup; GUI smoke limited to initial setup as documented above.
- [x] Perform fresh code review; fix important findings and rerun tests.
- [x] Prepare complete project and archive with truthful verification and limitations.
