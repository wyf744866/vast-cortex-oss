package cn.com.vastbase.vastcortex.agent.sandbox;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxStatus;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.DockerCommandRunner;
import cn.com.vastbase.vastcortex.agent.sandbox.probe.DockerSandboxProbe;
import cn.com.vastbase.vastcortex.agent.sandbox.runtime.AgentSandboxFilesystemFactory;
import cn.com.vastbase.vastcortex.agent.sandbox.service.AgentSandboxStatusService;
import cn.com.vastbase.vastcortex.agent.sandbox.support.AgentSandboxSettingsValidator;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSandboxWiringSliceTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SandboxSlice.class)
            .withPropertyValues("vast-cortex.agent.sandbox.enabled=false");

    @Test
    void sandboxBeansAssembleWhenDisabledAndDockerAbsent() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx).hasSingleBean(DockerCommandRunner.class);
            assertThat(ctx).hasSingleBean(DockerSandboxProbe.class);
            assertThat(ctx).hasSingleBean(AgentSandboxFilesystemFactory.class);
            assertThat(ctx).hasSingleBean(AgentSandboxStatusService.class);
            assertThat(ctx).hasSingleBean(AgentSandboxSettingsValidator.class);
            AgentSandboxStatus status = ctx.getBean(AgentSandboxStatusService.class).current();
            assertThat(status.enabled()).isFalse();
        });
    }

    @Configuration
    @EnableConfigurationProperties(AgentProperties.class)
    @ComponentScan(
            basePackages = "cn.com.vastbase.vastcortex.agent.sandbox",
            excludeFilters = @ComponentScan.Filter(
                    type = FilterType.ASSIGNABLE_TYPE,
                    classes = AgentSandboxWiringSliceTest.class))
    static class SandboxSlice {
    }
}
