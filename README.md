# Models + Spring AI RAG end-to-end test

This app uses Spring AI's modular RAG advisor and `ChatClient`, the Models 0.2.4
Spring AI adapter, and a qualified local Qwen3 ModelJar. It retrieves one document,
screens it with `GroundedRagPrompt`, augments the query, runs local inference, validates
the output with `GroundedAnswerPolicy`, and verifies both retrieval and generation.
The small deterministic lexical retriever keeps the example self-contained and isolates the
Spring AI RAG and Models generation path from any hosted embedding service.

This is an onboarding test for the Spring AI adapter with one small known
model. It is not a catalog-wide model/backend compatibility or release gate.

```bash
./run.sh
```

Success ends with `SPRING_AI_RAG_E2E_PASS`.
