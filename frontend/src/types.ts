export type Role = 'STUDENT' | 'REVIEWER'
export type User = { id: number; login: string; name: string; role: Role }
export type Session = { account: User; token: string }
export type Config = { demo: boolean; registration: boolean; reviewerAvailable: boolean }
export type Signals = { pending: number; unread: number; newestId: number; latestReply: number; total: number }
export type MaterialKey = 'ad' | 'chat' | 'letter'
export type Draft = Record<MaterialKey, string> & { company: string; position: string; city: string; version?: number }
export type Offer = Required<Draft> & { id: number; createdAt: number; updatedAt: number }
export type Summary = Pick<Offer, 'id' | 'company' | 'position' | 'city' | 'version' | 'updatedAt'> & {
  total: number; open: number; reviewing: boolean; unread: number
}
export type Status = 'DIFF' | 'FEE' | 'MISSING' | 'SAME'
export type Evidence = { value: string; quote: string; highlight: string; offset: number; caveat: string }
export type Item = { key: string; label: string; status: Status; summary: string; question: string; evidence: Evidence[] }
export type Confirmation = { key: string; note: string; updatedAt: number }
export type Review = {
  id: number; offerId: number | null; position: string | null; company: string | null; version: number
  excerpt: string; question: string; submittedAt: number; reply: string | null; repliedAt: number | null; readAt: number | null
}
export type Report = { offer: Offer; items: Item[]; confirmations: Confirmation[]; reviews: Review[] }
export const sources = [
  { key: 'ad', name: '招聘广告' }, { key: 'chat', name: 'HR 沟通' }, { key: 'letter', name: '录用通知' }
] as const
export const labels: Record<Status, string> = {
  DIFF: '口径不一', FEE: '费用提醒', MISSING: '信息缺失', SAME: '表述一致'
}
