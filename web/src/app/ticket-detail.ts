import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { Api, errorMessage } from './api';
import { Auth } from './auth';
import { MadridTimePipe, SlaLabelPipe, words } from './format';
import { Action, Comment, Priority, TicketView, User } from './models';

@Component({
  selector: 'app-ticket-detail',
  imports: [ReactiveFormsModule, RouterLink, MadridTimePipe, SlaLabelPipe],
  template: `
    <a routerLink="/tickets">← All tickets</a>
    @if (error()) {
      <p class="error" role="alert">{{ error() }}</p>
    }
    @if (view(); as v) {
      <h1>#{{ v.ticket.id }} {{ v.ticket.title }}</h1>
      <p class="description">{{ v.ticket.description }}</p>
      <dl class="card">
        <dt>Status</dt>
        <dd data-testid="status">{{ words(v.ticket.status) }}</dd>
        <dt>Priority</dt>
        <dd>{{ v.ticket.priority }}</dd>
        <dt>Reported by</dt>
        <dd>{{ v.ticket.requester }}, {{ v.ticket.createdAt | madrid }}</dd>
        <dt>Assignee</dt>
        <dd>{{ v.ticket.assignee ?? 'Nobody yet' }}</dd>
        <dt>First response</dt>
        <dd>
          <span class="sla" [class]="v.response.state">{{ v.response | slaLabel }}</span>
        </dd>
        <dt>Resolution</dt>
        <dd>
          <span class="sla" [class]="v.resolution.state">{{ v.resolution | slaLabel }}</span>
        </dd>
      </dl>

      @if (staff().length && open()) {
        <div class="card row">
          @if (isManager()) {
            <label>
              Assign to
              <select (change)="assign($event)" [disabled]="busy()">
                <option value="" disabled [selected]="!v.ticket.assigneeId">Choose…</option>
                @for (person of staff(); track person.id) {
                  <option [value]="person.id" [selected]="person.id === v.ticket.assigneeId">
                    {{ person.displayName }}
                  </option>
                }
              </select>
            </label>
            <label>
              Priority
              <select (change)="prioritize($event)" [disabled]="busy()">
                @for (p of priorities; track p) {
                  <option [value]="p" [selected]="p === v.ticket.priority">{{ p }}</option>
                }
              </select>
            </label>
          } @else if (!v.ticket.assigneeId) {
            <button type="button" (click)="takeIt()" [disabled]="busy()">Assign to me</button>
          }
        </div>
      }

      <h2>Conversation</h2>
      @for (c of comments(); track c.id) {
        <article class="comment" [class.internal]="c.internal">
          <header>
            {{ c.author }} · {{ c.createdAt | madrid }}
            @if (c.internal) {
              · <strong>Internal note</strong>
            }
          </header>
          <p>{{ c.body }}</p>
        </article>
      } @empty {
        <p>No messages yet.</p>
      }

      @if (v.ticket.status !== 'CLOSED') {
        <form class="card" [formGroup]="form" (ngSubmit)="send()">
          <label
            >Message <textarea formControlName="body" rows="3" maxlength="4000"></textarea>
          </label>
          @if (auth.user()?.role !== 'REQUESTER') {
            <label class="inline"
              ><input type="checkbox" formControlName="internal" /> Internal note</label
            >
          }
          <div class="buttons">
            <button type="submit" [disabled]="busy()">Send</button>
            @for (action of v.actions; track action) {
              <button type="button" class="quiet" (click)="act(action)" [disabled]="busy()">
                {{ labels[action] }}
              </button>
            }
          </div>
        </form>
      }
    } @else if (!error()) {
      <p>Loading…</p>
    }
  `,
})
export class TicketDetail implements OnInit {
  readonly id = input.required<string>();

  private readonly api = inject(Api);
  protected readonly auth = inject(Auth);
  protected readonly words = words;
  protected readonly view = signal<TicketView | null>(null);
  protected readonly comments = signal<Comment[]>([]);
  protected readonly staff = signal<User[]>([]);
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly priorities: Priority[] = ['P1', 'P2', 'P3', 'P4'];
  protected readonly labels: Record<Action, string> = {
    START: 'Start work',
    WAIT: 'Ask requester and pause',
    RESUME: 'Resume',
    RESOLVE: 'Resolve',
    REOPEN: 'Reopen',
    CLOSE: 'Confirm and close',
  };
  protected readonly isManager = computed(() => this.auth.user()?.role === 'MANAGER');
  protected readonly open = computed(
    () => !['RESOLVED', 'CLOSED'].includes(this.view()?.ticket.status ?? 'CLOSED'),
  );
  protected readonly form = inject(FormBuilder).nonNullable.group({ body: '', internal: false });

  ngOnInit() {
    this.load();
    if (this.auth.user()?.role !== 'REQUESTER') {
      this.api.staff().subscribe({
        next: (staff) => this.staff.set(staff),
        error: (error: unknown) => this.error.set(errorMessage(error)),
      });
    }
  }

  act(action: Action) {
    const body = this.form.controls.body.value.trim();
    if ((action === 'WAIT' || action === 'RESOLVE') && !body) {
      this.error.set('Write a message to the requester first.');
      return;
    }
    // a message written as an internal note must never reach the requester through an action
    if (body && this.form.controls.internal.value) {
      this.error.set('Send the internal note first, or untick "Internal note".');
      return;
    }
    this.change(this.api.act(this.ticketId(), action, this.version(), body), true);
  }

  send() {
    const { body, internal } = this.form.getRawValue();
    if (body.trim()) {
      this.change(this.api.comment(this.ticketId(), body, internal), true);
    }
  }

  takeIt() {
    this.change(this.api.assign(this.ticketId(), this.auth.user()!.id, this.version()), false);
  }

  assign(event: Event) {
    const assignee = Number((event.target as HTMLSelectElement).value);
    this.change(this.api.assign(this.ticketId(), assignee, this.version()), false);
  }

  prioritize(event: Event) {
    const priority = (event.target as HTMLSelectElement).value as Priority;
    this.change(this.api.prioritize(this.ticketId(), priority, this.version()), false);
  }

  private ticketId() {
    return Number(this.id());
  }

  private version() {
    return this.view()!.ticket.version;
  }

  private load() {
    this.api.ticket(this.ticketId()).subscribe({
      next: (view) => this.view.set(view),
      error: (error: unknown) => this.error.set(errorMessage(error)),
    });
    this.api.comments(this.ticketId()).subscribe({
      next: (comments) => this.comments.set(comments),
      error: (error: unknown) => this.error.set(errorMessage(error)),
    });
  }

  private change(request: Observable<TicketView>, clearMessage: boolean) {
    this.busy.set(true);
    this.error.set('');
    request.subscribe({
      next: (view) => {
        this.busy.set(false);
        this.view.set(view);
        if (clearMessage) {
          this.form.reset();
        }
        this.load();
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(errorMessage(error));
        // someone else got there first: show what the ticket looks like now, keep the draft
        if (error instanceof HttpErrorResponse && error.status === 409) {
          this.view.set(null);
          this.load();
        }
      },
    });
  }
}
