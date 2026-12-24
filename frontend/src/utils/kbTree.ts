import type { KbDocView } from '../types/kb'

export interface KbTreeNode {
  id: string
  label: string
  doc: KbDocView
  children: KbTreeNode[]
}

/** Build a sorted tree from the flat documents list; orphaned nodes are shown as roots. */
export function buildKbTree(docs: KbDocView[]): KbTreeNode[] {
  const nodes = new Map<string, KbTreeNode>()
  for (const doc of docs) {
    nodes.set(doc.id, { id: doc.id, label: doc.docName, doc, children: [] })
  }
  const roots: KbTreeNode[] = []
  for (const doc of docs) {
    const node = nodes.get(doc.id)
    if (!node) continue
    const parent = doc.parentId && nodes.get(doc.parentId)
    if (parent && parent.id !== doc.id) parent.children.push(node)
    else roots.push(node)
  }
  const sortNodes = (items: KbTreeNode[]): void => {
    items.sort((a, b) => a.doc.sortNo - b.doc.sortNo || a.label.localeCompare(b.label, 'zh-CN'))
    items.forEach((item) => sortNodes(item.children))
  }
  sortNodes(roots)
  return roots
}
