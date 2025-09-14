package cn.hehouhui.example.rag.context.persistence.repository;

import cn.hehouhui.example.rag.context.persistence.entity.EpisodicMemoryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 情节记忆JPA Repository
 * 提供通用的数据库访问接口，支持PostgreSQL、MySQL等
 * 
 * @author HeHui
 * @date 2025-09-14
 */
@Repository
public interface EpisodicMemoryJpaRepository extends JpaRepository<EpisodicMemoryEntity, String> {
    
    /**
     * 根据用户ID查询情节记忆
     */
    List<EpisodicMemoryEntity> findByUserIdOrderByCreatedTimeDesc(String userId, Pageable pageable);
    
    /**
     * 根据对话ID查询情节记忆
     */
    List<EpisodicMemoryEntity> findByConversationIdOrderByCreatedTimeDesc(String conversationId, Pageable pageable);
    
    /**
     * 根据时间范围查询情节记忆
     */
    @Query("SELECT e FROM EpisodicMemoryEntity e WHERE e.userId = :userId " +
           "AND e.createdTime BETWEEN :startTime AND :endTime " +
           "ORDER BY e.createdTime DESC")
    List<EpisodicMemoryEntity> findByUserIdAndTimeRange(
        @Param("userId") String userId,
        @Param("startTime") LocalDateTime startTime,
        @Param("endTime") LocalDateTime endTime,
        Pageable pageable
    );
    
    /**
     * 根据情节类型查询
     */
    List<EpisodicMemoryEntity> findByEpisodeTypeOrderByCreatedTimeDesc(String episodeType, Pageable pageable);
    
    /**
     * 根据用户ID和情节类型查询
     */
    List<EpisodicMemoryEntity> findByUserIdAndEpisodeTypeOrderByCreatedTimeDesc(
        String userId, String episodeType, Pageable pageable
    );
    
    /**
     * 根据重要性评分查询
     */
    @Query("SELECT e FROM EpisodicMemoryEntity e WHERE e.importanceScore >= :minScore " +
           "ORDER BY e.importanceScore DESC, e.createdTime DESC")
    List<EpisodicMemoryEntity> findByImportanceScoreGreaterThanEqual(
        @Param("minScore") Double minScore, Pageable pageable
    );
    
    /**
     * 删除过期数据
     */
    @Modifying
    @Query("DELETE FROM EpisodicMemoryEntity e WHERE e.createdTime < :beforeTime")
    int deleteByCreatedTimeBefore(@Param("beforeTime") LocalDateTime beforeTime);
    
    /**
     * 更新访问信息
     */
    @Modifying
    @Query("UPDATE EpisodicMemoryEntity e SET e.accessCount = e.accessCount + 1, " +
           "e.lastAccessTime = :accessTime WHERE e.id = :id")
    int updateAccessInfo(@Param("id") String id, @Param("accessTime") LocalDateTime accessTime);
    
    /**
     * 统计用户的情节记忆数量
     */
    long countByUserId(String userId);
    
    /**
     * 统计对话的情节记忆数量
     */
    long countByConversationId(String conversationId);
    
    /**
     * 获取用户最近的情节记忆
     */
    Optional<EpisodicMemoryEntity> findFirstByUserIdOrderByCreatedTimeDesc(String userId);
    
    /**
     * 获取对话最近的情节记忆
     */
    Optional<EpisodicMemoryEntity> findFirstByConversationIdOrderByCreatedTimeDesc(String conversationId);
    
    /**
     * 根据内容关键词搜索
     */
    @Query("SELECT e FROM EpisodicMemoryEntity e WHERE e.content LIKE %:keyword% " +
           "ORDER BY e.createdTime DESC")
    List<EpisodicMemoryEntity> findByContentContaining(@Param("keyword") String keyword, Pageable pageable);
    
    /**
     * 获取存储统计信息
     */
    @Query("SELECT COUNT(e), AVG(e.importanceScore), MAX(e.createdTime), MIN(e.createdTime) " +
           "FROM EpisodicMemoryEntity e")
    Object[] getStorageStats();
}