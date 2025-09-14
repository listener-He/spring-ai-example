package cn.hehouhui.example.context.manager;

import cn.hehouhui.example.rag.context.persistence.ContextPersistenceManager;
import cn.hehouhui.example.rag.context.persistence.model.UserProfile;
import cn.hehouhui.example.rag.context.persistence.model.UserProfileData;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 用户画像管理器
 * 负责管理用户的个人信息和偏好设置
 * 
 * @author HeHui
 * @date 2025-01-15
 */
@Component
public class UserProfileManager {
    
    private static final Logger log = LoggerFactory.getLogger(UserProfileManager.class);
    
    @Autowired
    private ContextPersistenceManager persistenceManager;
    
    /**
     * 获取用户画像
     * 
     * @param userId 用户ID
     * @return 用户画像
     */
    public UserProfile getUserProfile(String userId) {
        Optional<UserProfileData> profileData = persistenceManager.getUserProfile(userId);
        if (profileData.isPresent()) {
            return convertToUserProfile(profileData.get());
        } else {
            log.debug("创建新的用户画像: userId={}", userId);
            UserProfile profile = new UserProfile();
            profile.setUserId(userId);
            profile.setCreatedAt(LocalDateTime.now());
            profile.setUpdatedAt(LocalDateTime.now());
            profile.setInteractionCount(0);
            profile.setPreferences(new HashMap<>());
            profile.setInterests(new HashMap<>());
            profile.setBehaviorPatterns(new HashMap<>());
            
            // 保存到持久化存储
            UserProfileData data = convertToUserProfileData(profile);
            persistenceManager.saveUserProfile(userId, data);
            
            return profile;
        }
    }
    
    /**
     * 更新用户交互信息
     * 
     * @param userId 用户ID
     * @param query 用户查询
     * @param response AI响应
     */
    public void updateUserInteraction(String userId, String query, String response) {
        try {
            UserProfile profile = getUserProfile(userId);
            
            // 更新交互次数
            profile.setInteractionCount(profile.getInteractionCount() + 1);
            profile.setUpdatedAt(LocalDateTime.now());
            profile.setLastInteractionAt(LocalDateTime.now());
            
            // 分析并更新用户兴趣
            updateUserInterests(profile, query);
            
            // 分析并更新行为模式
            updateBehaviorPatterns(profile, query, response);
            
            log.debug("更新用户交互信息: userId={}, interactionCount={}", 
                userId, profile.getInteractionCount());
        } catch (Exception e) {
            log.error("更新用户交互信息失败: userId={}, error={}", userId, e.getMessage(), e);
        }
    }
    
    /**
     * 更新用户偏好
     * 
     * @param userId 用户ID
     * @param preferenceKey 偏好键
     * @param preferenceValue 偏好值
     */
    public void updateUserPreference(String userId, String preferenceKey, Object preferenceValue) {
        try {
            UserProfile profile = getUserProfile(userId);
            profile.getPreferences().put(preferenceKey, preferenceValue);
            profile.setUpdatedAt(LocalDateTime.now());
            
            log.debug("更新用户偏好: userId={}, key={}, value={}", 
                userId, preferenceKey, preferenceValue);
        } catch (Exception e) {
            log.error("更新用户偏好失败: userId={}, error={}", userId, e.getMessage(), e);
        }
    }
    
    /**
     * 获取用户偏好
     * 
     * @param userId 用户ID
     * @param preferenceKey 偏好键
     * @return 偏好值
     */
    public Object getUserPreference(String userId, String preferenceKey) {
        UserProfile profile = getUserProfile(userId);
        return profile.getPreferences().get(preferenceKey);
    }
    
    /**
     * 更新用户兴趣
     */
    private void updateUserInterests(UserProfile profile, String query) {
        // 简化实现：基于关键词提取兴趣
        String[] keywords = query.toLowerCase().split("\\s+");
        Map<String, Object> interests = profile.getInterests();
        
        for (String keyword : keywords) {
            if (keyword.length() > 2) { // 过滤短词
                Integer count = (Integer) interests.getOrDefault(keyword, 0);
                interests.put(keyword, count + 1);
            }
        }
    }
    
    /**
     * 更新行为模式
     */
    private void updateBehaviorPatterns(UserProfile profile, String query, String response) {
        Map<String, Object> patterns = profile.getBehaviorPatterns();
        
        // 记录查询长度偏好
        String queryLengthCategory = categorizeQueryLength(query.length());
        Integer queryLengthCount = (Integer) patterns.getOrDefault("queryLength_" + queryLengthCategory, 0);
        patterns.put("queryLength_" + queryLengthCategory, queryLengthCount + 1);
        
        // 记录交互时间模式
        LocalDateTime now = LocalDateTime.now();
        String timeCategory = categorizeTime(now.getHour());
        Integer timeCount = (Integer) patterns.getOrDefault("activeTime_" + timeCategory, 0);
        patterns.put("activeTime_" + timeCategory, timeCount + 1);
    }
    
    /**
     * 分类查询长度
     */
    private String categorizeQueryLength(int length) {
        if (length < 20) return "short";
        if (length < 100) return "medium";
        return "long";
    }
    
    /**
     * 分类时间段
     */
    private String categorizeTime(int hour) {
        if (hour >= 6 && hour < 12) return "morning";
        if (hour >= 12 && hour < 18) return "afternoon";
        if (hour >= 18 && hour < 22) return "evening";
        return "night";
    }
    
    /**
     * 清理过期的用户画像
     */
    public void cleanupExpiredProfiles() {
        // 委托给持久化管理器处理过期数据清理
        log.debug("清理过期用户画像");
        // 这里可以调用持久化管理器的清理方法
    }
    
    /**
     * 获取用户画像统计信息
     */
    public Map<String, Object> getStatistics() {
        // 从持久化管理器获取统计信息
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalUsers", 0); // 暂时返回0，需要持久化管理器支持
        stats.put("totalInteractions", 0);
        return stats;
    }
    
    /**
     * 转换UserProfileData到UserProfile
     */
    private UserProfile convertToUserProfile(UserProfileData data) {
        UserProfile profile = new UserProfile();
        profile.setUserId(data.getUserId());
        profile.setCreatedAt(data.getCreatedTime());
        profile.setUpdatedAt(data.getLastAccessTime());
        profile.setInteractionCount(data.getAccessCount());
        profile.setPreferences(new HashMap<>()); // UserProfileData的preferences是String格式
        profile.setInterests(new HashMap<>());
        profile.setBehaviorPatterns(new HashMap<>());
        return profile;
    }
    
    /**
     * 转换UserProfile到UserProfileData
     */
    private UserProfileData convertToUserProfileData(UserProfile profile) {
        UserProfileData data = new UserProfileData();
        data.setUserId(profile.getUserId());
        data.setCreatedTime(profile.getCreatedAt());
        data.setLastAccessTime(profile.getUpdatedAt());
        data.setAccessCount(profile.getInteractionCount());
        data.setPreferences(""); // 简化处理，不转换复杂的Map结构
        return data;
    }
}