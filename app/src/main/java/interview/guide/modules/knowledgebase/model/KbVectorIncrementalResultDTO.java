package interview.guide.modules.knowledgebase.model;

import java.util.List;

/**
 * 向量库增量写入结果摘要（供 Agent 观测与日志）。
 */
public record KbVectorIncrementalResultDTO(
    long knowledgeBaseId,
    int chunksTotal,
    int inserted,
    int skippedVectorDuplicate,
    int skippedKeywordDuplicate,
    int mergedPartialInserted,
    int skippedNoNewInfo,
    List<String> notes
) {}
