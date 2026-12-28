import { Component, inject } from '@angular/core';
import { Router, RouterLink, RouterOutlet } from '@angular/router';
import { Auth } from './auth';
import { words } from './format';

@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterOutlet],
  template: `
    <header>
      <a class="brand" routerLink="/tickets">Service desk</a>
      @if (auth.user(); as user) {
        <span>{{ user.displayName }} · {{ words(user.role) }}</span>
        <button type="button" class="quiet" (click)="signOut()">Sign out</button>
      }
    </header>
    <main><router-outlet /></main>
  `,
})
export class App {
  protected readonly auth = inject(Auth);
  private readonly router = inject(Router);
  protected readonly words = words;

  signOut() {
    this.auth.logout().subscribe(() => this.router.navigateByUrl('/login'));
  }
}
