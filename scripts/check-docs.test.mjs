import assert from 'node:assert/strict'
import test from 'node:test'
import { fileURLToPath } from 'node:url'
import { checkLocalLinks, checkPortableText, checkPromptAssets } from './check-docs.mjs'

const root = fileURLToPath(new URL('../', import.meta.url))

/** 使用运行时拼接的坏输入验证路径门禁，测试文件本身不持久化机器绝对路径。 */
test('拒绝盘符、UNC、Unix 家目录与文件 URI；允许 URL/API 与相对路径', () => {
    const slash = String.fromCharCode(47)
    const backslash = String.fromCharCode(92)
    const badPaths = [
        'Q:' + slash + 'team/source.md',
        'Q:' + backslash + 'team' + backslash + 'source.md',
        backslash.repeat(2) + 'host' + backslash + 'share',
        slash + 'home/member/source.md',
        slash + 'Users/member/source.md',
        slash + 'tmp/source.md',
        '~' + slash + 'source.md',
        'file:' + slash.repeat(3) + 'source.md',
    ]
    for (const source of badPaths) assert.equal(checkPortableText('sample.md', source).length, 1)
    const good = 'https://example.com/docs http://localhost:5173 /api/v1 docs/README.md ../AGENTS.md'
    assert.deepEqual(checkPortableText('sample.md', good), [])
    const regexSource = "const matcher = new RegExp(':[ " + backslash.repeat(2) + "t]*" + backslash.repeat(2) + "S')"
    assert.deepEqual(checkPortableText('sample.mjs', regexSource), [])
})

test('真实相对链接可解析，断链与越界失败，示例链接/URL/锚点跳过', () => {
    const good = '[根](../AGENTS.md) [网址](https://example.com) [锚点](#section)\n' +
        '```markdown\n[示例](missing.md)\n```'
    assert.deepEqual(checkLocalLinks(root, 'docs/sample.md', good), [])
    assert.equal(checkLocalLinks(root, 'docs/sample.md', '[缺失](missing.md)').length, 1)
    assert.equal(checkLocalLinks(root, 'docs/sample.md', '[越界](../../outside.md)').length, 1)
    assert.equal(checkLocalLinks(root, 'docs/sample.md', '[根路径](/AGENTS.md)').length, 1)
    assert.equal(checkLocalLinks(root, 'docs/sample.md', '[坏编码](bad%zz.md)').length, 1)
})

/** 完整元信息夹具验证漏登记、空字段、重复 ID 与错误分类的真实失败场景。 */
function promptSource() {
    return [
        '---', 'id: PRM-TEST-999', 'category: test', 'purpose: 示例', 'version: 1.0.0',
        'model: 未提供', 'owner: 待指派', 'created: 2026-10-09',
        'lastEvaluated: 待评估', 'effectScore: 待评估', 'inputs: [AGENTS.md]',
        'outputs: [检查]', 'relatedSpec: 无', 'notes: 待人工评审', '---',
    ].join('\n')
}

test('提示词必须有完整元信息、唯一 ID 和准确登记', () => {
    const file = 'prompts/test/PRM-TEST-999-示例.md'
    const source = promptSource()
    const index = '[`PRM-TEST-999`](./test/PRM-TEST-999-示例.md)'
    assert.deepEqual(checkPromptAssets([{ file, source }], index), [])
    assert.ok(checkPromptAssets([{ file, source }], '').some(item => item.message.includes('登记')))
    assert.ok(checkPromptAssets([{ file, source: source.replace('owner: 待指派', 'owner:') }], index)
        .some(item => item.message.includes('owner')))
    assert.ok(checkPromptAssets([{ file, source }, { file, source }], index)
        .some(item => item.message.includes('重复')))
    assert.ok(checkPromptAssets([{ file, source: source.replace('category: test', 'category: review') }], index)
        .some(item => item.message.includes('分类')))
    assert.ok(checkPromptAssets([], index).some(item => item.message.includes('不存在')))
})
