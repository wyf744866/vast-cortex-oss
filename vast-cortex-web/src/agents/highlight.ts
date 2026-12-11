/**
 * highlight.js 按需子集：首屏不加载，由 renderMarkdown 以 dynamic import 引入。
 * 语言面向知识问答常见产出（SQL / 配置片段）。
 */
import hljs from 'highlight.js/lib/core'
import bash from 'highlight.js/lib/languages/bash'
import java from 'highlight.js/lib/languages/java'
import json from 'highlight.js/lib/languages/json'
import plaintext from 'highlight.js/lib/languages/plaintext'
import sql from 'highlight.js/lib/languages/sql'
import typescript from 'highlight.js/lib/languages/typescript'
import 'highlight.js/styles/github.css'

hljs.registerLanguage('bash', bash)
hljs.registerLanguage('java', java)
hljs.registerLanguage('json', json)
hljs.registerLanguage('plaintext', plaintext)
hljs.registerLanguage('sql', sql)
hljs.registerLanguage('typescript', typescript)

hljs.registerAliases(['sh', 'shell'], { languageName: 'bash' })
hljs.registerAliases(['ts'], { languageName: 'typescript' })
hljs.registerAliases(['pgsql', 'postgres', 'oracle'], { languageName: 'sql' })

export default hljs
