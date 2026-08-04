package demo.models.springai;

import static org.modeljars.catalog.Qwen3_0_6b_Q4_0.MODEL;

import com.integrallis.models.api.SamplingOptions;
import com.integrallis.models.rag.GroundedAnswerPolicy;
import com.integrallis.models.rag.GroundedRagPrompt;
import com.integrallis.models.rag.GroundingDocument;
import com.integrallis.models.spring.ai.ModelsSpringAiChatModel;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import org.modeljars.ModelJars;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.QueryAugmenter;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;

public final class SpringAiRagApp {
  private static final List<Knowledge> KNOWLEDGE =
      List.of(
          new Knowledge("atlas", "Atlas telemetry", "The Atlas telemetry service listens on TCP port 4317."),
          new Knowledge("backup", "Backup policy", "Database backups are retained for 30 days."),
          new Knowledge("audit", "Audit policy", "Audit logs are retained for 90 days."));

  private SpringAiRagApp() {}

  public static void main(String[] args) {
    var policy = GroundedAnswerPolicy.productionDefault();
    var defaults =
        SamplingOptions.builder()
            .temperature(0.0f)
            .maxTokens(128)
            .build();
    var lastRetrievedIds = new java.util.ArrayList<String>();
    var lastEvidence = new java.util.concurrent.atomic.AtomicReference<List<GroundingDocument>>();

    DocumentRetriever retriever =
        query -> {
          var hits = retrieve(query.text(), 1);
          lastRetrievedIds.clear();
          hits.forEach(hit -> lastRetrievedIds.add(hit.id()));
          return hits.stream()
              .map(hit -> new Document(hit.id(), hit.text(), Map.of("title", hit.title())))
              .toList();
        };
    QueryAugmenter augmenter =
        (query, documents) -> {
          var evidence =
              java.util.stream.IntStream.range(0, documents.size())
                  .mapToObj(
                      index -> {
                        var document = documents.get(index);
                        return new GroundingDocument(
                            document.getId(),
                            document.getMetadata().get("title").toString(),
                            document.getText(),
                            8.0f,
                            index + 1);
                      })
                  .toList();
          lastEvidence.set(evidence);
          var prompt = GroundedRagPrompt.prepare(policy, query.text(), evidence);
          if (!prompt.generationAllowed()) {
            throw new IllegalStateException("Retrieval rejected: " + prompt.decision());
          }
          return new Query(prompt.text(), query.history(), query.context());
        };

    var question = "Which port does the Atlas telemetry service use?";
    try (var advisorExecutor = Executors.newVirtualThreadPerTaskExecutor();
        var runtime = ModelJars.openRuntime(MODEL)) {
      var advisor =
          RetrievalAugmentationAdvisor.builder()
              .documentRetriever(retriever)
              .queryAugmenter(augmenter)
              .taskExecutor(advisorExecutor::execute)
              .build();
      var chatModel =
          new ModelsSpringAiChatModel(runtime.pipeline(), runtime.chatTemplate(), defaults);
      var client = ChatClient.builder(chatModel).defaultAdvisors(advisor).build();
      var answer =
          client.prompt().user(question).call().content();
      var grounded = policy.apply(question, lastEvidence.get(), answer);
      answer = grounded.text();

      System.out.println("Template: " + runtime.chatTemplate().id());
      System.out.println("Backend: " + runtime.pipeline().diagnostics().backend());
      System.out.println("Retrieved: " + lastRetrievedIds);
      System.out.println("Grounding: " + grounded.decision());
      System.out.println("Answer: " + answer);
      if (!lastRetrievedIds.equals(List.of("atlas"))) {
        throw new AssertionError("Expected Atlas to be retrieved, got: " + lastRetrievedIds);
      }
      if (answer == null || !answer.contains("4317")) {
        throw new AssertionError("Expected a grounded answer containing 4317, got: " + answer);
      }
      System.out.println("SPRING_AI_RAG_E2E_PASS");
    }
  }

  private static List<Knowledge> retrieve(String query, int limit) {
    var queryTerms = terms(query);
    return KNOWLEDGE.stream()
        .map(document -> new ScoredKnowledge(document, overlap(queryTerms, terms(document.title() + " " + document.text()))))
        .filter(hit -> hit.score() > 0)
        .sorted(Comparator.comparingInt(ScoredKnowledge::score).reversed())
        .limit(limit)
        .map(ScoredKnowledge::document)
        .toList();
  }

  private static int overlap(Set<String> left, Set<String> right) {
    return (int) left.stream().filter(right::contains).count();
  }

  private static Set<String> terms(String text) {
    return java.util.Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
        .filter(term -> term.length() > 2)
        .filter(term -> !Set.of("the", "does", "which", "use").contains(term))
        .collect(Collectors.toSet());
  }

  private record Knowledge(String id, String title, String text) {}

  private record ScoredKnowledge(Knowledge document, int score) {}
}
