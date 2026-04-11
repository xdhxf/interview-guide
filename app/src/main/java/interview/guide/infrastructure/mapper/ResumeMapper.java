package interview.guide.infrastructure.mapper;

import interview.guide.common.model.AsyncTaskStatus;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import interview.guide.modules.resume.model.ResumeAnalysisEntity;
import interview.guide.modules.resume.model.ResumeDetailDTO;
import interview.guide.modules.resume.model.ResumeEntity;
import interview.guide.modules.resume.model.ResumeListItemDTO;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 简历相关的对象映射。
 * <p>
 * 原为 MapStruct 接口；在部分 IDE/注解处理环境下，生成代码中对 {@link java.util.ArrayList}（尤其配合
 * {@code List<Object>}）会触发 “erroneous element ArrayList”，导致实现类无法生成。此处改为手写
 * Spring {@code @Component}，逻辑与原 {@code ResumeMapperImpl} 一致。
 * <p>
 * JSON 字段（strengthsJson、suggestionsJson）仍在 Service 层解析后传入 {@link #toAnalysisHistoryDTO}。
 */
@Component
public class ResumeMapper {

    public ResumeAnalysisResponse.ScoreDetail toScoreDetail(ResumeAnalysisEntity entity) {
        if (entity == null) {
            return null;
        }
        int contentScore = nullToZero(entity.getContentScore());
        int structureScore = nullToZero(entity.getStructureScore());
        int skillMatchScore = nullToZero(entity.getSkillMatchScore());
        int expressionScore = nullToZero(entity.getExpressionScore());
        int projectScore = nullToZero(entity.getProjectScore());
        return new ResumeAnalysisResponse.ScoreDetail(
            contentScore, structureScore, skillMatchScore, expressionScore, projectScore
        );
    }

    public ResumeListItemDTO toListItemDTO(
        ResumeEntity resume,
        Integer latestScore,
        LocalDateTime lastAnalyzedAt,
        Integer interviewCount
    ) {
        return new ResumeListItemDTO(
            resume.getId(),
            resume.getOriginalFilename(),
            resume.getFileSize(),
            resume.getUploadedAt(),
            resume.getAccessCount(),
            latestScore,
            lastAnalyzedAt,
            interviewCount
        );
    }

    public ResumeListItemDTO toListItemDTOBasic(ResumeEntity entity) {
        if (entity == null) {
            return null;
        }
        return new ResumeListItemDTO(
            entity.getId(),
            entity.getOriginalFilename(),
            entity.getFileSize(),
            entity.getUploadedAt(),
            entity.getAccessCount(),
            null,
            null,
            null
        );
    }

    public ResumeDetailDTO toDetailDTOBasic(ResumeEntity entity) {
        if (entity == null) {
            return null;
        }
        List<ResumeDetailDTO.AnalysisHistoryDTO> analyses = null;
        List<Object> interviews = null;
        return new ResumeDetailDTO(
            entity.getId(),
            entity.getOriginalFilename(),
            entity.getFileSize(),
            entity.getContentType(),
            entity.getStorageUrl(),
            entity.getUploadedAt(),
            entity.getAccessCount(),
            entity.getResumeText(),
            entity.getAnalyzeStatus(),
            entity.getAnalyzeError(),
            analyses,
            interviews
        );
    }

    public ResumeDetailDTO.AnalysisHistoryDTO toAnalysisHistoryDTO(
        ResumeAnalysisEntity entity,
        List<String> strengths,
        List<Object> suggestions
    ) {
        if (entity == null && strengths == null && suggestions == null) {
            return null;
        }
        Long id = null;
        Integer overallScore = null;
        Integer contentScore = null;
        Integer structureScore = null;
        Integer skillMatchScore = null;
        Integer expressionScore = null;
        Integer projectScore = null;
        String summary = null;
        LocalDateTime analyzedAt = null;
        if (entity != null) {
            id = entity.getId();
            overallScore = entity.getOverallScore();
            contentScore = entity.getContentScore();
            structureScore = entity.getStructureScore();
            skillMatchScore = entity.getSkillMatchScore();
            expressionScore = entity.getExpressionScore();
            projectScore = entity.getProjectScore();
            summary = entity.getSummary();
            analyzedAt = entity.getAnalyzedAt();
        }
        List<String> strengthsCopy = strengths == null ? null : new ArrayList<>(strengths);
        List<Object> suggestionsCopy = suggestions == null ? null : new ArrayList<>(suggestions);
        return new ResumeDetailDTO.AnalysisHistoryDTO(
            id, overallScore, contentScore, structureScore, skillMatchScore, expressionScore,
            projectScore, summary, analyzedAt, strengthsCopy, suggestionsCopy
        );
    }

    public List<ResumeDetailDTO.AnalysisHistoryDTO> toAnalysisHistoryDTOList(
        List<ResumeAnalysisEntity> entities,
        Function<ResumeAnalysisEntity, List<String>> strengthsExtractor,
        Function<ResumeAnalysisEntity, List<Object>> suggestionsExtractor
    ) {
        if (entities == null) {
            return null;
        }
        return entities.stream()
            .map(e -> toAnalysisHistoryDTO(e, strengthsExtractor.apply(e), suggestionsExtractor.apply(e)))
            .toList();
    }

    public ResumeAnalysisEntity toAnalysisEntity(ResumeAnalysisResponse response) {
        if (response == null) {
            return null;
        }
        ResumeAnalysisEntity resumeAnalysisEntity = new ResumeAnalysisEntity();
        resumeAnalysisEntity.setContentScore(responseScoreDetailContentScore(response));
        resumeAnalysisEntity.setStructureScore(responseScoreDetailStructureScore(response));
        resumeAnalysisEntity.setSkillMatchScore(responseScoreDetailSkillMatchScore(response));
        resumeAnalysisEntity.setExpressionScore(responseScoreDetailExpressionScore(response));
        resumeAnalysisEntity.setProjectScore(responseScoreDetailProjectScore(response));
        resumeAnalysisEntity.setOverallScore(response.overallScore());
        resumeAnalysisEntity.setSummary(response.summary());
        return resumeAnalysisEntity;
    }

    public void updateAnalysisEntity(ResumeAnalysisResponse response, ResumeAnalysisEntity entity) {
        if (response == null) {
            return;
        }
        entity.setContentScore(responseScoreDetailContentScore(response));
        entity.setStructureScore(responseScoreDetailStructureScore(response));
        entity.setSkillMatchScore(responseScoreDetailSkillMatchScore(response));
        entity.setExpressionScore(responseScoreDetailExpressionScore(response));
        entity.setProjectScore(responseScoreDetailProjectScore(response));
        entity.setOverallScore(response.overallScore());
        entity.setSummary(response.summary());
    }

    private static int nullToZero(Integer value) {
        return value != null ? value : 0;
    }

    private static Integer responseScoreDetailContentScore(ResumeAnalysisResponse resumeAnalysisResponse) {
        ResumeAnalysisResponse.ScoreDetail scoreDetail = resumeAnalysisResponse.scoreDetail();
        if (scoreDetail == null) {
            return null;
        }
        return scoreDetail.contentScore();
    }

    private static Integer responseScoreDetailStructureScore(ResumeAnalysisResponse resumeAnalysisResponse) {
        ResumeAnalysisResponse.ScoreDetail scoreDetail = resumeAnalysisResponse.scoreDetail();
        if (scoreDetail == null) {
            return null;
        }
        return scoreDetail.structureScore();
    }

    private static Integer responseScoreDetailSkillMatchScore(ResumeAnalysisResponse resumeAnalysisResponse) {
        ResumeAnalysisResponse.ScoreDetail scoreDetail = resumeAnalysisResponse.scoreDetail();
        if (scoreDetail == null) {
            return null;
        }
        return scoreDetail.skillMatchScore();
    }

    private static Integer responseScoreDetailExpressionScore(ResumeAnalysisResponse resumeAnalysisResponse) {
        ResumeAnalysisResponse.ScoreDetail scoreDetail = resumeAnalysisResponse.scoreDetail();
        if (scoreDetail == null) {
            return null;
        }
        return scoreDetail.expressionScore();
    }

    private static Integer responseScoreDetailProjectScore(ResumeAnalysisResponse resumeAnalysisResponse) {
        ResumeAnalysisResponse.ScoreDetail scoreDetail = resumeAnalysisResponse.scoreDetail();
        if (scoreDetail == null) {
            return null;
        }
        return scoreDetail.projectScore();
    }
}
