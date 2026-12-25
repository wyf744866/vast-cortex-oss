import type {
  AgentSandboxConfig,
  AgentSandboxIsolationScope,
  AgentSandboxMode,
} from '@/api/agentDefinitions'

export interface AgentSandboxForm {
  mode: AgentSandboxMode
  image: string
  isolationScope: AgentSandboxIsolationScope
}

export function defaultSandboxForm(): AgentSandboxForm {
  return {
    mode: 'LOCAL',
    image: '',
    isolationScope: 'USER',
  }
}

export function normalizeSandboxRead(
  sandbox: AgentSandboxConfig | null | undefined,
): AgentSandboxForm {
  const mode = sandbox?.mode === 'DOCKER' ? 'DOCKER' : 'LOCAL'
  const image = sandbox?.image != null ? sandbox.image : ''
  const isolationScope = sandbox?.isolationScope === 'SESSION' ? 'SESSION' : 'USER'
  return { mode, image, isolationScope }
}

export function buildSandboxWrite(form: AgentSandboxForm): AgentSandboxConfig {
  return {
    mode: form.mode,
    image: form.image,
    isolationScope: form.isolationScope,
  }
}

export function isDockerSandboxMode(mode: string | undefined): boolean {
  return mode === 'DOCKER'
}
