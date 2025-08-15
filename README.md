# Spring AI RAG 示例项目

基于Spring AI框架构建的RAG(Retrieval-Augmented Generation)示例项目，展示了如何使用向量检索增强生成能力。

## 项目概述

本项目演示了如何使用Spring AI构建一个完整的RAG应用，包括文档检索、对话记忆、查询优化等功能。项目采用现代化的Java技术栈，支持多种向量存储后端。

## 技术栈

- **核心框架**: Spring Boot 3.3, Spring AI 1.0
- **AI模型**: OpenAI (GPT-3.5-turbo, text-embedding-ada-002)
- **向量存储**: PostgreSQL with pgvector, Elasticsearch
- **聊天记忆**: Elasticsearch
- **缓存**: Redis
- **链路追踪**: OpenTelemetry, Zipkin
- **构建工具**: Maven
- **Java版本**: Java 21

## 功能特性

1. **文档检索**: 支持从多种向量存储中检索相关文档
2. **对话记忆**: 基于Elasticsearch的持久化对话记忆管理
3. **查询优化**: 支持查询压缩、重写和扩展
4. **缓存机制**: 多级缓存提升系统性能
5. **重试机制**: 容错处理和重试策略
6. **性能监控**: 链路追踪和指标监控
7. **配置管理**: 灵活的配置项支持

## 系统架构