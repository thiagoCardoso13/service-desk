import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api, errorMessage } from './api';
import { SlaLabelPipe, words } from './format';
import { TicketView } from './models';

@Component({
  selector: 'app-ticket-list',
  imports: [RouterLink, SlaLabelPipe],
  template: `
    <div class="title">
      <h1>Tickets</h1>
      <a class="button" routerLink="/tickets/new">New ticket</a>
    </div>
    <label class="inline">
      <input type="checkbox" [checked]="openOnly()" (change)="openOnly.set(!openOnly())" /> Open
      only
    </label>
    @if (error()) {
      <p class="error" role="alert">{{ error() }}</p>
    } @else if (!tickets()) {
      <p>Loading…</p>
    } @else {
      <div class="scroll">
        <table>
          <thead>
            <tr>
              <th>#</th>
              <th>Title</th>
              <th>Priority</th>
              <th>Status</th>
              <th>Assignee</th>
              <th>First response</th>
              <th>Resolution</th>
            </tr>
          </thead>
          <tbody>
            @for (row of shown(); track row.ticket.id) {
              <tr>
                <td>{{ row.ticket.id }}</td>
                <td>
                  <a [routerLink]="['/tickets', row.ticket.id]">{{ row.ticket.title }}</a>
                </td>
                <td>{{ row.ticket.priority }}</td>
                <td>{{ words(row.ticket.status) }}</td>
                <td>{{ row.ticket.assignee ?? '—' }}</td>
                <td>
                  <span class="sla" [class]="row.response.state">{{
                    row.response | slaLabel
                  }}</span>
                </td>
                <td>
                  <span class="sla" [class]="row.resolution.state">{{
                    row.resolution | slaLabel
                  }}</span>
                </td>
              </tr>
            } @empty {
              <tr>
                <td colspan="7">No tickets to show.</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
    <p class="hint">Deadlines count Monday to Friday, 09:00 to 18:00, Elche time.</p>
  `,
})
export class TicketList implements OnInit {
  private readonly api = inject(Api);
  protected readonly words = words;
  protected readonly tickets = signal<TicketView[] | null>(null);
  protected readonly openOnly = signal(true);
  protected readonly error = signal('');
  protected readonly shown = computed(() =>
    (this.tickets() ?? []).filter(
      (row) => !this.openOnly() || !['RESOLVED', 'CLOSED'].includes(row.ticket.status),
    ),
  );

  ngOnInit() {
    this.api.tickets().subscribe({
      next: (tickets) => this.tickets.set(tickets),
      error: (error: unknown) => this.error.set(errorMessage(error)),
    });
  }
}
