import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { errorMessage } from './api';
import { Auth } from './auth';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule],
  template: `
    <h1>Sign in</h1>
    <form class="card" [formGroup]="form" (ngSubmit)="submit()">
      <label>Username <input formControlName="username" autocomplete="username" /></label>
      <label>
        Password
        <input type="password" formControlName="password" autocomplete="current-password" />
      </label>
      @if (error()) {
        <p class="error" role="alert">{{ error() }}</p>
      }
      <button type="submit" [disabled]="form.invalid || busy()">Sign in</button>
    </form>
    <p class="hint">
      Demo accounts, all with password <code>demo-pass-1</code>: <code>ana</code> and
      <code>bruno</code> report problems, <code>carla</code> and <code>diego</code> fix them,
      <code>elena</code> manages.
    </p>
  `,
})
export class Login {
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    username: ['', Validators.required],
    password: ['', Validators.required],
  });
  protected readonly error = signal('');
  protected readonly busy = signal(false);

  submit() {
    const { username, password } = this.form.getRawValue();
    this.busy.set(true);
    this.error.set('');
    this.auth.login(username.trim(), password).subscribe({
      next: () => this.router.navigateByUrl('/tickets'),
      error: (error: unknown) => {
        this.busy.set(false);
        const refused = error instanceof HttpErrorResponse && error.status === 401;
        this.error.set(refused ? 'Wrong username or password.' : errorMessage(error));
      },
    });
  }
}
