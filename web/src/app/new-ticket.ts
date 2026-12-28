import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api, errorMessage } from './api';
import { Auth } from './auth';
import { Priority } from './models';

const notBlank = Validators.pattern(/[\s\S]*\S[\s\S]*/);

@Component({
  selector: 'app-new-ticket',
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <h1>New ticket</h1>
    <form class="card" [formGroup]="form" (ngSubmit)="submit()">
      <label>Title <input formControlName="title" maxlength="120" /></label>
      <label
        >What happens? <textarea formControlName="description" rows="5" maxlength="4000"></textarea>
      </label>
      <label>
        Priority
        <select formControlName="priority">
          @if (auth.user()?.role !== 'REQUESTER') {
            <option value="P1">P1 · work has stopped</option>
          }
          <option value="P2">P2 · badly affected</option>
          <option value="P3">P3 · normal</option>
          <option value="P4">P4 · when possible</option>
        </select>
      </label>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
      <div class="buttons">
        <button type="submit" [disabled]="form.invalid || busy()">Create ticket</button>
        <a routerLink="/tickets">Cancel</a>
      </div>
    </form>
  `,
})
export class NewTicket {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly auth = inject(Auth);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    title: ['', [Validators.required, notBlank]],
    description: ['', [Validators.required, notBlank]],
    priority: ['P3' as Priority],
  });
  protected readonly error = signal('');
  protected readonly busy = signal(false);

  submit() {
    if (this.form.invalid || this.busy()) {
      return;
    }
    const { title, description, priority } = this.form.getRawValue();
    this.busy.set(true);
    this.api.create(title, description, priority).subscribe({
      next: (view) => this.router.navigate(['/tickets', view.ticket.id]),
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(errorMessage(error));
      },
    });
  }
}
