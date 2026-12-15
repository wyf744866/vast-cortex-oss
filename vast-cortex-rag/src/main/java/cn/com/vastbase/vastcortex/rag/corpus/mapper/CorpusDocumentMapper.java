package cn.com.vastbase.vastcortex.rag.corpus.mapper;

import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * rag_corpus_document 表行访问。条件抢占与按状态计数见 XML。
 */
public interface CorpusDocumentMapper extends BaseMapper<CorpusDocumentRecord> {

    /**
     * 条件抢占：仅当当前 status 属于 fromStatuses 时更新为 toStatus。
     *
     * @return 影响行数；0 表示未抢到
     */
    int claimStatus(
            @Param("id") Long id,
            @Param("fromStatuses") Collection<String> fromStatuses,
            @Param("toStatus") String toStatus,
            @Param("updatedAt") java.time.Instant updatedAt);

    /**
     * 按语料统计各 status 行数；返回 map 的 key 为 status，value 为 count。
     */
    List<Map<String, Object>> countByStatus(@Param("corpusKey") String corpusKey);
}
