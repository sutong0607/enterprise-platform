import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import ElementPlus, { ElMessageBox } from 'element-plus'
import { nextTick } from 'vue'
import { vAuth } from '../../../directives/auth'
import { useAuthStore } from '../../../stores/auth'
import type { KbDocView, KbVersionView } from '../../../types/kb'

const mocks = vi.hoisted(() => ({
  listKbSpaces: vi.fn(),
  createKbSpace: vi.fn(),
  updateKbSpace: vi.fn(),
  deleteKbSpace: vi.fn(),
  listKbDocs: vi.fn(),
  getKbDoc: vi.fn(),
  createKbDoc: vi.fn(),
  updateKbDoc: vi.fn(),
  deleteKbDoc: vi.fn(),
  publishKbDoc: vi.fn(),
  rollbackKbDoc: vi.fn(),
  listKbVersions: vi.fn(),
  getKbOptions: vi.fn(),
  searchGlobal: vi.fn(),
}))

vi.mock('../../../api/kb', () => ({
  listKbSpaces: mocks.listKbSpaces,
  createKbSpace: mocks.createKbSpace,
  updateKbSpace: mocks.updateKbSpace,
  deleteKbSpace: mocks.deleteKbSpace,
  listKbDocs: mocks.listKbDocs,
  getKbDoc: mocks.getKbDoc,
  createKbDoc: mocks.createKbDoc,
  updateKbDoc: mocks.updateKbDoc,
  deleteKbDoc: mocks.deleteKbDoc,
  publishKbDoc: mocks.publishKbDoc,
  rollbackKbDoc: mocks.rollbackKbDoc,
  listKbVersions: mocks.listKbVersions,
  getKbOptions: mocks.getKbOptions,
}))
vi.mock('../../../api/search', () => ({ searchGlobal: mocks.searchGlobal }))
vi.mock('vue-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue-router')>()
  return { ...actual, useRoute: () => ({ query: {} }) }
})

import KbView from '../index.vue'

function space() {
  return {
    id: 'sp1',
    spaceName: 'S12 知识库',
    description: '测试空间',
    visibility: 'PUBLIC' as const,
    visibleRoles: [],
    ownerId: '1',
    createdAt: '2026-12-25 10:00:00',
    updatedAt: '2026-12-25 10:00:00',
  }
}

function doc(overrides: Partial<KbDocView> = {}): KbDocView {
  return {
    id: 'doc1',
    spaceId: 'sp1',
    parentId: '0',
    docName: 'S12 测试文档',
    docType: 'DOC',
    content: '# S12 测试文档\n\n这是 **正文** 内容',
    visibility: 'INHERIT',
    visibleRoles: [],
    status: 'PUBLISHED',
    currentVersion: 1,
    publishedVersion: 1,
    sortNo: 10,
    createdBy: '1',
    createdAt: '2026-12-25 10:00:00',
    updatedAt: '2026-12-25 10:00:00',
    ...overrides,
  }
}

function folder(): KbDocView {
  return doc({ id: 'dir1', docName: 'S12 目录', docType: 'DIR', content: null, sortNo: 1 })
}

function version(v: number, content: string): KbVersionView {
  return {
    id: `ver${v}`,
    docId: 'doc1',
    versionNo: v,
    docName: 'S12 测试文档',
    content,
    remark: v === 1 ? 'first' : 'second',
    createdBy: '1',
    createdAt: '2026-12-25 10:00:00',
  }
}

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
  for (const fn of Object.values(mocks)) fn.mockReset()
  mocks.listKbSpaces.mockResolvedValue([space()])
  mocks.getKbOptions.mockResolvedValue({
    roles: [{ id: '1', code: 'SUPER_ADMIN', name: '超级管理员' }],
  })
  mocks.listKbDocs.mockResolvedValue([folder(), doc()])
  mocks.getKbDoc.mockImplementation((id: string) =>
    Promise.resolve(id === 'doc2' ? doc({ id: 'doc2', docName: 'S12 全文命中文档' }) : doc()),
  )
  mocks.listKbVersions.mockResolvedValue([version(1, '# S12 测试文档\n\n这是 **正文** 内容')])
  mocks.publishKbDoc.mockResolvedValue(doc({ currentVersion: 2, publishedVersion: 2 }))
  mocks.rollbackKbDoc.mockResolvedValue(
    doc({ currentVersion: 3, publishedVersion: 3, content: '# S12 测试文档\n\n回滚内容' }),
  )
  mocks.searchGlobal.mockResolvedValue({
    keyword: '测试',
    total: 1,
    engine: 'mysql',
    tookMs: 5,
    groups: [
      {
        type: 'KB_DOC',
        label: '知识库',
        total: 1,
        items: [
          {
            type: 'KB_DOC',
            id: 'doc2',
            title: 'S12 全文命中文档',
            snippet: '通过统一 SearchEngine 搜索到的内容',
            url: '/kb/doc?docId=doc2',
            permissionCode: 'kb:doc:read',
          },
        ],
      },
    ],
  })
  useAuthStore().permissions = [
    'kb:space:list',
    'kb:space:create',
    'kb:space:update',
    'kb:space:delete',
    'kb:doc:list',
    'kb:doc:read',
    'kb:doc:edit',
    'kb:doc:publish',
    'kb:doc:rollback',
    'kb:doc:delete',
    'search:global:use',
  ]
})

function mountPage() {
  return mount(KbView, {
    global: { plugins: [pinia, ElementPlus], directives: { auth: vAuth } },
  })
}

async function openDocByTitle(wrapper: ReturnType<typeof mountPage>, title: string) {
  const node = wrapper.findAll('.el-tree-node__content').find((item) => item.text().includes(title))
  if (!node) throw new Error(`tree node ${title} not found`)
  await node.trigger('click')
  await flushPromises()
  await nextTick()
}

describe('KbView (知识库)', () => {
  it('renders the tree, opens a Markdown document and runs unified full-text search', async () => {
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()

    expect(mocks.listKbSpaces).toHaveBeenCalled()
    expect(mocks.listKbDocs).toHaveBeenCalledWith('sp1')
    const treeText = wrapper.find('[data-testid="kb-tree"]').text()
    expect(treeText).toContain('S12 目录')
    expect(treeText).toContain('S12 测试文档')

    await openDocByTitle(wrapper, 'S12 测试文档')
    expect(mocks.getKbDoc).toHaveBeenCalledWith('doc1')
    expect(wrapper.find('[data-testid="kb-doc-title"]').text()).toBe('S12 测试文档')
    const html = wrapper.find('[data-testid="kb-markdown"]').html()
    expect(html).toContain('<h1>S12 测试文档</h1>')
    expect(html).toContain('<strong>正文</strong>')

    await wrapper.find('[data-testid="kb-search-input"]').setValue('测试')
    await wrapper.find('[data-testid="kb-search-button"]').trigger('click')
    await flushPromises()
    expect(mocks.searchGlobal).toHaveBeenCalledWith({
      keyword: '测试',
      types: 'KB_DOC',
      limit: 20,
    })
    const hits = wrapper.findAll('[data-testid="kb-search-result"]')
    expect(hits).toHaveLength(1)
    expect(hits[0].text()).toContain('S12 全文命中文档')
    await hits[0].trigger('click')
    await flushPromises()
    expect(mocks.getKbDoc).toHaveBeenCalledWith('doc2')
    expect(wrapper.find('[data-testid="kb-doc-title"]').text()).toBe('S12 全文命中文档')
  })

  it('publishes the draft, lists versions and rolls back through the version dialog', async () => {
    const confirmSpy = vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    const wrapper = mountPage()
    await flushPromises()
    await nextTick()
    await openDocByTitle(wrapper, 'S12 测试文档')

    await wrapper.find('[data-testid="kb-doc-publish"]').trigger('click')
    await flushPromises()
    expect(confirmSpy).toHaveBeenCalled()
    expect(mocks.publishKbDoc).toHaveBeenCalledWith('doc1')
    expect(mocks.listKbDocs.mock.calls.length).toBeGreaterThanOrEqual(2)

    await wrapper.find('[data-testid="kb-doc-versions"]').trigger('click')
    await flushPromises()
    expect(mocks.listKbVersions).toHaveBeenCalledWith('doc1')
    const dialog = wrapper.find('[data-testid="kb-version-dialog"]')
    expect(dialog.exists()).toBe(true)
    expect(dialog.text()).toContain('first')

    await dialog.find('[data-testid="kb-rollback"]').trigger('click')
    await flushPromises()
    expect(mocks.rollbackKbDoc).toHaveBeenCalledWith('doc1', 1)
    expect(wrapper.find('[data-testid="kb-doc-title"]').text()).toBe('S12 测试文档')
    expect(wrapper.find('[data-testid="kb-markdown"]').text()).toContain('回滚内容')
    confirmSpy.mockRestore()
    wrapper.unmount()
  })
})
