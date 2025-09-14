package cn.hehouhui.example.rag.context.persistence;

import cn.hehouhui.example.rag.context.persistence.model.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 持久化功能单元测试
 * 验证数据模型类的基本功能
 */
public class PersistenceIntegrationTest {

    @Test
    public void testWorkingMemoryDataModel() {
        // 测试WorkingMemoryData数据模型
        String userId = "test-user-1";
        String conversationId = "test-conversation-1";
        
        WorkingMemoryData data = new WorkingMemoryData(userId, conversationId, "query", "Test content");
        
        assertNotNull(data.getId(), "ID应该自动生成");
        assertEquals(userId, data.getUserId());
        assertEquals(conversationId, data.getConversationId());
        assertEquals("query", data.getContextType());
        assertEquals("Test content", data.getContent());
        assertNotNull(data.getCreatedTime());
        assertEquals(1, data.getAccessCount());
        
        // 测试访问计数递增
        data.incrementAccessCount();
        assertEquals(2, data.getAccessCount());
    }
    
    @Test
    public void testUserProfileDataModel() {
        // 测试UserProfileData数据模型
        String userId = "test-user-1";
        String conversationId = "test-conversation-1";
        
        UserProfileData data = new UserProfileData("profile-1", userId, conversationId, "Technology");
        
        assertEquals("profile-1", data.getId());
        assertEquals(userId, data.getUserId());
        assertEquals(conversationId, data.getConversationId());
        assertEquals("Technology", data.getDomain());
        assertNotNull(data.getCreatedTime());
        assertEquals(0, data.getAccessCount());
        
        // 测试标签操作
        data.addTag("Java");
        data.addTag("Spring");
        assertTrue(data.hasTags());
        assertEquals(2, data.getTags().size());
        
        data.removeTag("Java");
        assertEquals(1, data.getTags().size());
        
        // 测试访问计数递增
        data.incrementAccessCount();
        assertEquals(1, data.getAccessCount());
    }
    
    @Test
    public void testSemanticMemoryDataModel() {
        // 测试SemanticMemoryData数据模型
        SemanticMemoryData data = new SemanticMemoryData();
        data.setUserId("test-user-1");
        data.setConversationId("test-conversation-1");
        data.setContent("Test semantic content");
        data.setEmbedding(new float[]{0.1f, 0.2f, 0.3f});
        
        assertEquals("test-user-1", data.getUserId());
        assertEquals("test-conversation-1", data.getConversationId());
        assertEquals("Test semantic content", data.getContent());
        assertNotNull(data.getEmbedding());
        assertEquals(3, data.getEmbedding().length);
    }
    
    @Test
    public void testEpisodicMemoryDataModel() {
        // 测试EpisodicMemoryData数据模型
        EpisodicMemoryData data = new EpisodicMemoryData();
        data.setUserId("test-user-1");
        data.setConversationId("test-conversation-1");
        data.setContent("Test episodic content");
        data.setEpisodeType("user_query");
        data.setCreatedTime(LocalDateTime.now());
        
        assertEquals("test-user-1", data.getUserId());
        assertEquals("test-conversation-1", data.getConversationId());
        assertEquals("Test episodic content", data.getContent());
        assertEquals("user_query", data.getEpisodeType());
        assertNotNull(data.getCreatedTime());
    }
}