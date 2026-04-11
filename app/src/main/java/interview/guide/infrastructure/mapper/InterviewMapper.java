package interview.guide.infrastructure.mapper;

import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewDetailDTO;
import interview.guide.modules.interview.model.InterviewReportDTO;
import interview.guide.modules.interview.model.InterviewSessionEntity;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 面试相关的对象映射。
 * <p>
 * 原为 MapStruct 接口；在部分 IDE/注解处理环境下，生成代码中对 {@link java.util.ArrayList}（尤其配合
 * {@code List<String>} 等）会触发 “erroneous element ArrayList”，导致实现类无法生成。此处改为手写
 * Spring {@code @Component}，逻辑与原 {@code InterviewMapperImpl} 一致。
 * <p>
 * JSON 字段仍在 Service 层解析后传入 {@link #toDetailDTO} 等。
 */
@Component
public class InterviewMapper {

    // ========== QuestionEvaluation 映射 ==========

    public InterviewReportDTO.QuestionEvaluation toQuestionEvaluation(InterviewAnswerEntity entity) {
        if (entity == null) {
            return null;
        }
        return new InterviewReportDTO.QuestionEvaluation(
            nullIndexToZero(entity.getQuestionIndex()),
            entity.getQuestion(),
            entity.getCategory(),
            entity.getUserAnswer(),
            nullScoreToZero(entity.getScore()),
            entity.getFeedback()
        );
    }

    public List<InterviewReportDTO.QuestionEvaluation> toQuestionEvaluations(List<InterviewAnswerEntity> entities) {
        if (entities == null) {
            return null;
        }
        List<InterviewReportDTO.QuestionEvaluation> list = new ArrayList<>(entities.size());
        for (InterviewAnswerEntity interviewAnswerEntity : entities) {
            list.add(toQuestionEvaluation(interviewAnswerEntity));
        }
        return list;
    }

    // ========== AnswerDetailDTO 映射 ==========

    public InterviewDetailDTO.AnswerDetailDTO toAnswerDetailDTO(
        InterviewAnswerEntity entity,
        List<String> keyPoints
    ) {
        if (entity == null && keyPoints == null) {
            return null;
        }
        Integer questionIndex = null;
        String question = null;
        String category = null;
        String userAnswer = null;
        Integer score = null;
        String feedback = null;
        String referenceAnswer = null;
        LocalDateTime answeredAt = null;
        if (entity != null) {
            questionIndex = entity.getQuestionIndex();
            question = entity.getQuestion();
            category = entity.getCategory();
            userAnswer = entity.getUserAnswer();
            score = entity.getScore();
            feedback = entity.getFeedback();
            referenceAnswer = entity.getReferenceAnswer();
            answeredAt = entity.getAnsweredAt();
        }
        List<String> keyPointsCopy = null;
        if (keyPoints != null) {
            keyPointsCopy = new ArrayList<>(keyPoints);
        }
        return new InterviewDetailDTO.AnswerDetailDTO(
            questionIndex,
            question,
            category,
            userAnswer,
            score,
            feedback,
            referenceAnswer,
            keyPointsCopy,
            answeredAt
        );
    }

    public List<InterviewDetailDTO.AnswerDetailDTO> toAnswerDetailDTOList(
        List<InterviewAnswerEntity> entities,
        Function<InterviewAnswerEntity, List<String>> keyPointsExtractor
    ) {
        return entities.stream()
            .map(e -> toAnswerDetailDTO(e, keyPointsExtractor.apply(e)))
            .toList();
    }

    // ========== InterviewDetailDTO 映射 ==========

    public InterviewDetailDTO toDetailDTO(
        InterviewSessionEntity session,
        List<Object> questions,
        List<String> strengths,
        List<String> improvements,
        List<Object> referenceAnswers,
        List<InterviewDetailDTO.AnswerDetailDTO> answers
    ) {
        if (session == null && questions == null && strengths == null && improvements == null && referenceAnswers == null && answers == null) {
            return null;
        }
        String status = session != null && session.getStatus() != null ? session.getStatus().toString() : null;
        String evaluateStatus = session != null && session.getEvaluateStatus() != null
            ? session.getEvaluateStatus().name()
            : null;
        return new InterviewDetailDTO(
            session != null ? session.getId() : null,
            session != null ? session.getSessionId() : null,
            session != null ? session.getTotalQuestions() : null,
            status,
            evaluateStatus,
            session != null ? session.getEvaluateError() : null,
            session != null ? session.getOverallScore() : null,
            session != null ? session.getOverallFeedback() : null,
            session != null ? session.getCreatedAt() : null,
            session != null ? session.getCompletedAt() : null,
            copyNullableObjectList(questions),
            copyNullableStringList(strengths),
            copyNullableStringList(improvements),
            copyNullableObjectList(referenceAnswers),
            copyNullableAnswerList(answers)
        );
    }

    private static List<Object> copyNullableObjectList(List<Object> list) {
        if (list == null) {
            return null;
        }
        return new ArrayList<>(list);
    }

    private static List<String> copyNullableStringList(List<String> list) {
        if (list == null) {
            return null;
        }
        return new ArrayList<>(list);
    }

    private static List<InterviewDetailDTO.AnswerDetailDTO> copyNullableAnswerList(
        List<InterviewDetailDTO.AnswerDetailDTO> list
    ) {
        if (list == null) {
            return null;
        }
        return new ArrayList<>(list);
    }

    // ========== InterviewSessionEntity 更新映射 ==========

    public void updateSessionFromReport(InterviewReportDTO report, InterviewSessionEntity session) {
        if (report == null) {
            return;
        }
        session.setOverallScore(report.overallScore());
        session.setOverallFeedback(report.overallFeedback());
    }

    // ========== 面试历史列表项映射 ==========

    public Map<String, Object> toInterviewHistoryItem(InterviewSessionEntity session) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", session.getId());
        map.put("sessionId", session.getSessionId());
        map.put("totalQuestions", session.getTotalQuestions());
        map.put("status", session.getStatus().toString());
        map.put("evaluateStatus", session.getEvaluateStatus() != null ? session.getEvaluateStatus().name() : null);
        map.put("evaluateError", session.getEvaluateError());
        map.put("overallScore", session.getOverallScore());
        map.put("createdAt", session.getCreatedAt());
        map.put("completedAt", session.getCompletedAt());
        return map;
    }

    public List<Object> toInterviewHistoryList(List<InterviewSessionEntity> sessions) {
        return sessions.stream()
            .map(this::toInterviewHistoryItem)
            .map(m -> (Object) m)
            .toList();
    }

    private static int nullIndexToZero(Integer value) {
        return value != null ? value : 0;
    }

    private static int nullScoreToZero(Integer value) {
        return value != null ? value : 0;
    }
}
