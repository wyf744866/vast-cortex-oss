package cn.com.vastbase.vastcortex.agent.definition;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动后若编排定义表为空，写入默认可编辑助手。
 * 经 Spring 代理调用 {@link AgentDefinitionService#create}，保证 {@code @Transactional} 生效。
 * {@code knowledges} 缺省为空：需要检索范围时在控制台「知识库」分段勾选后保存即可。
 */
@Component
public class DefaultAssistantBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DefaultAssistantBootstrap.class);

    private final AgentDefinitionService agentDefinitionService;

    public DefaultAssistantBootstrap(AgentDefinitionService agentDefinitionService) {
        this.agentDefinitionService = agentDefinitionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (agentDefinitionService.hasAnyDefinition()) {
            return;
        }
        String agentId = AgentDefinitionConstants.DEFAULT_ASSISTANT_AGENT_ID;
        AgentDefinitionSpec spec = AgentDefinitionSpec.of(
                agentId,
                AgentDefinitionConstants.DEFAULT_ASSISTANT_NAME,
                AgentDefinitionConstants.DEFAULT_ASSISTANT_DESCRIPTION,
                true,
                AgentDefinitionConfig.defaults());
        try {
            agentDefinitionService.create(spec, AgentDefinitionConstants.SYSTEM_ACTOR);
            log.info("Seeded default assistant agent_id={}", agentId);
        } catch (VastCortexConflictException ignored) {
            log.info("Default assistant already present, skip seed: {}", agentId);
        } catch (RuntimeException e) {
            log.error("Failed to seed default assistant agent_id={}", agentId, e);
        }
    }
}
