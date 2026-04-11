package interview.guide.infrastructure.mapper;

import interview.guide.modules.knowledgebase.model.KnowledgeBaseEntity;
import interview.guide.modules.knowledgebase.model.KnowledgeBaseListItemDTO;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库实体到列表项 DTO 的映射。
 * <p>
 * 原为 MapStruct 接口；在部分 IDE/注解处理环境下，生成类中对 {@link ArrayList} 的用法会触发
 * “erroneous element ArrayList” 导致实现无法生成。此处改为手写 Spring Bean，逻辑与原先生成代码一致。
 */
@Component
public class KnowledgeBaseMapper {

    public KnowledgeBaseListItemDTO toListItemDTO(KnowledgeBaseEntity entity) {
        if (entity == null) {
            return null;
        }
        return new KnowledgeBaseListItemDTO(
            entity.getId(),
            entity.getName(),
            entity.getCategory(),
            entity.getOriginalFilename(),
            entity.getFileSize(),
            entity.getContentType(),
            entity.getUploadedAt(),
            entity.getLastAccessedAt(),
            entity.getAccessCount(),
            entity.getQuestionCount(),
            entity.getVectorStatus(),
            entity.getVectorError(),
            entity.getChunkCount()
        );
    }

    public List<KnowledgeBaseListItemDTO> toListItemDTOList(List<KnowledgeBaseEntity> entities) {
        if (entities == null) {
            return null;
        }
        List<KnowledgeBaseListItemDTO> list = new ArrayList<>(entities.size());
        for (KnowledgeBaseEntity entity : entities) {
            list.add(toListItemDTO(entity));
        }
        return list;
    }
}
