package com.pharmachain.ai;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Compliance copilot: tool calling over the live database, RAG over the compliance documents and
 * medicine / FDA reference tools.
 *
 * Token budget: every tool round re-sends the system prompt, all tool definitions and the results
 * so far. To stay inside Groq's free tier (about 8,000 tokens per minute) the copilot only sends
 * the tool groups a question needs, and only adds RAG context for regulatory questions:
 * <ul>
 *   <li>always: CoreDataTools (overview, medicines, batches) and WebSearchTool (drug and FDA info);</li>
 *   <li>by keyword: QualityAuditTools, SupplyChainTools, SalesTools, DashboardAiTools;</li>
 *   <li>ADMIN only: StaffTools; ADMIN / AUDITOR / QUALITY_ASSURANCE: ReadOnlySqlTool;</li>
 *   <li>a question that matches no keyword (e.g. "tell me about Omsergy") gets the core tools,
 *       which already cover medicines, batches and the plant overview.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ComplianceCopilotService {

    private static final Pattern QUALITY = Pattern.compile(
            "\\bqc\\b|quality|\\btest|assay|dissolution|\\bfail|\\bpass|recall|audit|ledger|signature|serial|authentic"
                    + "|verify|deviation|analyst|\\boos\\b|\\blab\\b|release|reject|quarantin|history|who did|changed");
    private static final Pattern SUPPLY = Pattern.compile(
            "material|\\braw\\b|\\bapi\\b|excipient|stock|warehouse|inventor|reorder|shortage|facilit|plant|transfer"
                    + "|equipment|calibrat|maintenan|machine|storage|hazard|inflammab|lot\\b|lots\\b|ingredient|formula|composition");
    private static final Pattern SALES = Pattern.compile(
            "sale|sold|sell|revenue|invoice|customer|hospital|distributor|buyer|bought|purchase|supplier|account"
                    + "|contract|price|value|top\\b|best|market|order|paid|how much|earn|income|demand");
    private static final Pattern DASHBOARD = Pattern.compile(
            "shortage|reorder|expir|risk|trace|dashboard|unsold");
    private static final Pattern STAFF = Pattern.compile(
            "staff|employee|operator|department|\\bteam\\b|\\bhr\\b|shift|who works|people|manager|supervisor|worker");
    private static final Pattern REGULATORY = Pattern.compile(
            "fda|cfr|\\bgmp|cgmp|regulat|guideline|complian|part 11|\\bsop|procedure|trigger|\\brule|policy|why"
                    + "|blocked|cannot|can't|allowed|requirement|\\bich\\b|e-?sign");

    /**
     * Replaces Spring AI's default RAG template, which tells the model to refuse whenever the
     * retrieved documents don't contain the answer - that made the copilot say "I don't know"
     * even though the tools had the data.
     */
    private static final PromptTemplate RAG_TEMPLATE = new PromptTemplate("""
            {query}

            Reference excerpts from the company's compliance documents (use them if relevant,
            otherwise ignore them and use your tools):
            ---------------------
            {question_answer_context}
            ---------------------
            """);

    private final ChatClient chatClient;
    private final VectorStore vectorStore;
    private final CoreDataTools coreDataTools;
    private final QualityAuditTools qualityAuditTools;
    private final SupplyChainTools supplyChainTools;
    private final SalesTools salesTools;
    private final StaffTools staffTools;
    private final ReadOnlySqlTool readOnlySqlTool;
    private final DashboardAiTools dashboardAiTools;
    private final WebSearchTool webSearchTool;

    public String ask(String question) {
        Object[] tools = selectTools(question);
        boolean useRag = question != null && REGULATORY.matcher(question.toLowerCase(Locale.ROOT)).find();
        try {
            return call(question, tools, useRag);
        } catch (Exception first) {
            if (useRag && !isRateLimit(first)) {
                // Usually Ollama (embeddings) is not running: answer without the document search.
                log.warn("Copilot call with RAG failed ({}), retrying without RAG", first.getMessage());
                try {
                    return call(question, tools, false);
                } catch (Exception second) {
                    return explain(second);
                }
            }
            return explain(first);
        }
    }

    private String call(String question, Object[] tools, boolean useRag) {
        ChatClient.ChatClientRequestSpec spec = chatClient.prompt().user(question).tools(tools);
        if (useRag) {
            spec = spec.advisors(QuestionAnswerAdvisor.builder(vectorStore)
                    .searchRequest(SearchRequest.builder().topK(3).similarityThreshold(0.55).build())
                    .promptTemplate(RAG_TEMPLATE)
                    .build());
        }
        String answer = spec.call().content();
        return (answer != null && !answer.isBlank())
                ? answer
                : "I wasn't able to generate a response for that question. Please try rephrasing it.";
    }

    /** Picks the tool groups for this question; see the class comment. */
    Object[] selectTools(String question) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        List<Object> tools = new ArrayList<>();
        tools.add(coreDataTools);
        tools.add(webSearchTool);

        boolean quality = QUALITY.matcher(q).find();
        boolean supply = SUPPLY.matcher(q).find();
        boolean sales = SALES.matcher(q).find();
        boolean dashboard = DASHBOARD.matcher(q).find();

        if (quality) {
            tools.add(qualityAuditTools);
        }
        if (supply) {
            tools.add(supplyChainTools);
        }
        if (sales) {
            tools.add(salesTools);
        }
        if (dashboard) {
            tools.add(dashboardAiTools);
        }
        if (AiRows.hasRole("ADMIN") && STAFF.matcher(q).find()) {
            tools.add(staffTools);
        }
        if (AiRows.hasRole("ADMIN") || AiRows.hasRole("AUDITOR") || AiRows.hasRole("QUALITY_ASSURANCE")) {
            tools.add(readOnlySqlTool);
        }
        if (log.isDebugEnabled()) {
            log.debug("Copilot tool groups: {}", tools.stream().map(t -> t.getClass().getSimpleName()).toList());
        }
        return tools.toArray();
    }

    private static boolean isRateLimit(Throwable e) {
        String m = messageChain(e);
        return m.contains("429") || m.contains("413") || m.contains("rate limit") || m.contains("rate_limit")
                || m.contains("too large") || m.contains("tokens per minute");
    }

    private static String explain(Exception e) {
        log.error("AI copilot call failed", e);
        String m = messageChain(e);
        if (isRateLimit(e)) {
            return "⏳ The AI provider's rate limit was reached (Groq's free tier allows about 8,000 tokens "
                    + "per minute). Please wait about a minute and ask again, or ask a narrower question "
                    + "(for example one medicine or one batch).";
        }
        if (m.contains("401") || m.contains("invalid api key") || m.contains("invalid_api_key")
                || m.contains("api key")) {
            return "🔑 The AI service is not configured: set a valid GROQ_API_KEY in the .env file and "
                    + "restart the app (docker compose up -d).";
        }
        return "Sorry, the AI service encountered an error: " + e.getMessage();
    }

    private static String messageChain(Throwable e) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) {
            sb.append(' ').append(t.getMessage());
        }
        return sb.toString().toLowerCase(Locale.ROOT);
    }
}
