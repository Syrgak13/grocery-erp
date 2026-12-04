import type { CategoryView } from '@/shared/api/types'

export interface CategoryNode {
  category: CategoryView
  children: CategoryView[]
}

/** Дерево двух уровней (FR-031): корни по алфавиту, внутри — подкатегории по алфавиту. */
export function buildCategoryTree(categories: readonly CategoryView[]): CategoryNode[] {
  const byName = (a: CategoryView, b: CategoryView) => a.name.localeCompare(b.name, 'ru')
  return categories
    .filter((category) => category.parentId === null)
    .sort(byName)
    .map((root) => ({ category: root, children: categories.filter((c) => c.parentId === root.id).sort(byName) }))
}

/** Пункты выбора категории: подкатегория показывается с родителем («Молочные / Кефир»). */
export function categoryOptions(categories: readonly CategoryView[]): { id: number; label: string }[] {
  return buildCategoryTree(categories).flatMap(({ category, children }) => [
    { id: category.id, label: category.name },
    ...children.map((child) => ({ id: child.id, label: `${category.name} / ${child.name}` })),
  ])
}
