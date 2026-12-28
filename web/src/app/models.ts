export type Role = 'REQUESTER' | 'AGENT' | 'MANAGER';
export type Priority = 'P1' | 'P2' | 'P3' | 'P4';
export type Status = 'NEW' | 'IN_PROGRESS' | 'WAITING' | 'RESOLVED' | 'CLOSED';
export type Action = 'START' | 'WAIT' | 'RESUME' | 'RESOLVE' | 'REOPEN' | 'CLOSE';
export type SlaState = 'OK' | 'AT_RISK' | 'PAUSED' | 'MET' | 'BREACHED';

export interface User {
  id: number;
  username: string;
  displayName: string;
  role: Role;
}

export interface Ticket {
  id: number;
  title: string;
  description: string;
  priority: Priority;
  status: Status;
  requester: string;
  assigneeId: number | null;
  assignee: string | null;
  version: number;
  createdAt: string;
}

export interface Sla {
  state: SlaState;
  due: string | null;
}

export interface TicketView {
  ticket: Ticket;
  response: Sla;
  resolution: Sla;
  actions: Action[];
}

export interface Comment {
  id: number;
  author: string;
  body: string;
  internal: boolean;
  createdAt: string;
}
