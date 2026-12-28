import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Action, Comment, Priority, TicketView, User } from './models';

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  tickets() {
    return this.http.get<TicketView[]>('/api/tickets');
  }

  ticket(id: number) {
    return this.http.get<TicketView>(`/api/tickets/${id}`);
  }

  comments(id: number) {
    return this.http.get<Comment[]>(`/api/tickets/${id}/comments`);
  }

  staff() {
    return this.http.get<User[]>('/api/staff');
  }

  create(title: string, description: string, priority: Priority) {
    return this.http.post<TicketView>('/api/tickets', { title, description, priority });
  }

  act(id: number, action: Action, version: number, comment: string) {
    return this.http.post<TicketView>(`/api/tickets/${id}/actions`, { action, version, comment });
  }

  comment(id: number, body: string, internal: boolean) {
    return this.http.post<TicketView>(`/api/tickets/${id}/comments`, { body, internal });
  }

  assign(id: number, assigneeId: number, version: number) {
    return this.http.post<TicketView>(`/api/tickets/${id}/assignee`, { assigneeId, version });
  }

  prioritize(id: number, priority: Priority, version: number) {
    return this.http.post<TicketView>(`/api/tickets/${id}/priority`, { priority, version });
  }
}

/** The server explains refusals in the `detail` field of a problem response. */
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse && typeof error.error?.detail === 'string') {
    return error.error.detail;
  }
  return 'Something went wrong. Check your connection and try again.';
}
