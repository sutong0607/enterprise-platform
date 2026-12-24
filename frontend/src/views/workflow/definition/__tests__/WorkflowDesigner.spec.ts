import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { nextTick } from 'vue'
import type { WorkflowDefinitionModel } from '../../../../types/workflow'

interface FakeCell {
  id: string
  isNode(): boolean
  isEdge(): boolean
  getData(): unknown
  setData(data: unknown, opts?: { overwrite?: boolean }): void
}

vi.mock('@antv/x6', () => {
  class FakeNode implements FakeCell {
    id: string
    data: unknown
    label: string
    attrs: Record<string, unknown>
    constructor(options: Record<string, unknown>) {
      this.id = String(options.id)
      this.data = options.data
      this.label = String(options.label ?? '')
      this.attrs = (options.attrs as Record<string, unknown>) ?? {}
    }
    isNode(): boolean {
      return true
    }
    isEdge(): boolean {
      return false
    }
    getData(): unknown {
      return this.data
    }
    setData(data: unknown, opts?: { overwrite?: boolean }): void {
      this.data = opts?.overwrite ? data : { ...(this.data as object), ...(data as object) }
    }
    setAttrByPath(path: string, value: unknown): void {
      if (path === 'label/text') this.label = String(value)
    }
    getLabel(): string {
      return this.label
    }
  }
  class FakeEdge implements FakeCell {
    id: string
    source: string
    target: string
    data: unknown
    labels: unknown = []
    constructor(options: Record<string, unknown>, id: string) {
      this.id = id
      this.source = String((options.source as { cell?: string } | undefined)?.cell ?? '')
      this.target = String((options.target as { cell?: string } | undefined)?.cell ?? '')
      this.data = options.data
    }
    isNode(): boolean {
      return false
    }
    isEdge(): boolean {
      return true
    }
    getData(): unknown {
      return this.data
    }
    setData(data: unknown, opts?: { overwrite?: boolean }): void {
      this.data = opts?.overwrite ? data : { ...(this.data as object), ...(data as object) }
    }
    getSourceCellId(): string {
      return this.source
    }
    getTargetCellId(): string {
      return this.target
    }
    setLabels(labels: unknown): void {
      this.labels = labels
    }
  }
  class FakeGraph {
    nodes: FakeNode[] = []
    edges: FakeEdge[] = []
    private edgeSeq = 0
    constructor(options: Record<string, unknown>) {
      void options
    }
    on(): void {}
    addNode(options: Record<string, unknown>): FakeNode {
      const node = new FakeNode(options)
      this.nodes.push(node)
      return node
    }
    addEdge(options: Record<string, unknown>): FakeEdge {
      const edge = new FakeEdge(options, `edge_${++this.edgeSeq}`)
      this.edges.push(edge)
      return edge
    }
    getNodes(): FakeNode[] {
      return this.nodes
    }
    getEdges(): FakeEdge[] {
      return this.edges
    }
    getCellById(id: string): FakeCell | null {
      return this.nodes.find((n) => n.id === id) ?? this.edges.find((e) => e.id === id) ?? null
    }
    clearCells(): void {
      this.nodes = []
      this.edges = []
    }
    getConnectedEdges(node: FakeNode): FakeEdge[] {
      return this.edges.filter((e) => e.source === node.id || e.target === node.id)
    }
    removeCell(cell: FakeCell): void {
      this.nodes = this.nodes.filter((n) => n.id !== cell.id)
      this.edges = this.edges.filter((e) => e.id !== cell.id)
    }
    dispose(): void {}
  }
  return { Graph: FakeGraph, Shape: { Edge: class {} } }
})

import WorkflowDesigner from '../WorkflowDesigner.vue'

function initial(): WorkflowDefinitionModel {
  return {
    nodes: [
      { key: 'start', name: '发起', type: 'START' },
      {
        key: 'review',
        name: '会签审批',
        type: 'APPROVAL',
        approvalMode: 'ALL',
        approver: { type: 'USER', userIds: ['2', '3'] },
      },
      { key: 'end', name: '结束', type: 'END' },
    ],
    edges: [
      { from: 'start', to: 'review' },
      { from: 'review', to: 'end' },
    ],
    settings: { rejectPolicy: 'TO_STARTER' },
  }
}

type DesignerVm = {
  getDefinition: () => WorkflowDefinitionModel
  addNode: (type: string) => void
  applyJson: () => void
  removeSelected: () => void
  setDefinition: (model: WorkflowDefinitionModel) => void
}

function mountDesigner(model: WorkflowDefinitionModel) {
  const wrapper = mount(WorkflowDesigner, {
    props: { initial: model },
    global: { plugins: [ElementPlus] },
  })
  return { wrapper, vm: wrapper.vm as unknown as DesignerVm }
}

beforeEach(() => {
  // Each test mounts a fresh designer and its fake graph.
})

describe('WorkflowDesigner (AntV X6 designer save payload)', () => {
  it('renders the initial definition into X6 cells and serializes it for saving', async () => {
    const { wrapper, vm } = mountDesigner(initial())
    await flushPromises()
    await nextTick()

    const def = vm.getDefinition()
    expect(def.nodes.map((n) => n.key)).toEqual(['start', 'review', 'end'])
    expect(def.nodes[1].approver).toEqual({ type: 'USER', userIds: ['2', '3'] })
    expect(def.edges).toEqual([
      { from: 'start', to: 'review' },
      { from: 'review', to: 'end' },
    ])
    expect(wrapper.find('[data-testid="designer-canvas"]').exists()).toBe(true)
    const json = (wrapper.find('[data-testid="designer-json"]').element as HTMLTextAreaElement)
      .value
    expect(JSON.parse(json).nodes).toHaveLength(3)
  })

  it('adds an APPROVAL node and exposes the new definition for save; removeSelected drops it again', async () => {
    const { vm } = mountDesigner({
      nodes: [
        { key: 'start', name: '发起', type: 'START' },
        { key: 'end', name: '结束', type: 'END' },
      ],
      edges: [{ from: 'start', to: 'end' }],
      settings: { rejectPolicy: 'TO_STARTER' },
    })
    await flushPromises()

    vm.addNode('APPROVAL')
    await nextTick()
    const withNode = vm.getDefinition()
    expect(withNode.nodes).toHaveLength(3)
    const added = withNode.nodes.find((n) => n.type === 'APPROVAL')
    expect(added).toBeTruthy()
    expect(added?.key).toBe('approval_1')
    expect(added?.approvalMode).toBe('ALL')
    expect(added?.approver).toEqual({ type: 'USER', userIds: [] })
    expect(withNode.edges).toHaveLength(1)

    vm.removeSelected()
    await nextTick()
    expect(vm.getDefinition().nodes).toHaveLength(2)
  })

  it('applies an edited JSON definition back into the graph and serializes the saved result', async () => {
    const { wrapper, vm } = mountDesigner(initial())
    await flushPromises()
    const edited: WorkflowDefinitionModel = {
      nodes: [
        { key: 'start', name: '发起', type: 'START' },
        {
          key: 'review',
          name: '法务复核',
          type: 'APPROVAL',
          approvalMode: 'ANY',
          approver: { type: 'ROLE', roleCode: 'LEGAL' },
          timeoutSeconds: 300,
          timeoutAction: 'AUTO_APPROVE',
        },
        { key: 'end', name: '结束', type: 'END' },
      ],
      edges: [
        { from: 'start', to: 'review' },
        { from: 'review', to: 'end' },
      ],
      settings: { rejectPolicy: 'TO_PREVIOUS' },
    }
    await wrapper.find('[data-testid="designer-json"]').setValue(JSON.stringify(edited))
    await wrapper.find('[data-testid="designer-apply-json"]').trigger('click')
    await nextTick()

    expect(vm.getDefinition()).toEqual(edited)
    const json = (wrapper.find('[data-testid="designer-json"]').element as HTMLTextAreaElement)
      .value
    expect(JSON.parse(json).nodes[1].name).toBe('法务复核')
  })
})
