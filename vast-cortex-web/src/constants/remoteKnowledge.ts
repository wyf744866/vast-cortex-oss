/**
 * 远程知识库检索 / 试搜常量。
 * 与后端 RemoteKnowledgeDefaults、RagflowKnowledgeAdapter 对齐；
 * 试搜表单占位提示用；Agent 绑定持久化覆盖见 knowledges.remote[].retrievalConfig。
 */

/** 对应 RemoteKnowledgeDefaults.RETRIEVAL_TOP_K_DEFAULT */
export const REMOTE_KNOWLEDGE_TOP_K_DEFAULT = 8

/** 对应 RemoteKnowledgeDefaults.RETRIEVAL_TOP_K_MAX */
export const REMOTE_KNOWLEDGE_TOP_K_MAX = 50

/** 对应 RemoteKnowledgeDefaults.SIMILARITY_THRESHOLD_DEFAULT */
export const REMOTE_KNOWLEDGE_SIMILARITY_THRESHOLD_DEFAULT = 0.2

/** 对应 RemoteKnowledgeDefaults.RESULT_MAX_CHARS_DEFAULT */
export const REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_DEFAULT = 800

/** 对应 RemoteKnowledgeDefaults.RESULT_MAX_CHARS_MAX */
export const REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_MAX = 4000

/** 对应 RagflowKnowledgeAdapter.VECTOR_SIMILARITY_WEIGHT_DEFAULT */
export const REMOTE_KNOWLEDGE_VECTOR_SIMILARITY_WEIGHT_DEFAULT = 0.3

/** 对应 RagflowKnowledgeAdapter.EXTRA_VECTOR_SIMILARITY_WEIGHT */
export const REMOTE_KNOWLEDGE_EXTRA_VECTOR_WEIGHT_KEY = 'vectorSimilarityWeight'

/** 对应 RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_DEFAULT */
export const REMOTE_KNOWLEDGE_DATASET_PAGE_SIZE = 20

/** 对应 RemoteKnowledgeDefaults.TRIAL_SEARCH_MAX_DATASETS */
export const REMOTE_KNOWLEDGE_TRIAL_MAX_DATASETS = 16

/** 试搜数据集名称筛选防抖（毫秒）；纯前端交互，后端无对应项 */
export const REMOTE_KNOWLEDGE_DATASET_SEARCH_DEBOUNCE_MS = 300

/** 数据集下拉触底加载阈值（px）；纯前端交互 */
export const REMOTE_KNOWLEDGE_DATASET_SCROLL_BOTTOM_GAP_PX = 24
