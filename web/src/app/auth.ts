import { HttpClient, HttpErrorResponse, HttpInterceptorFn, HttpParams } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of, switchMap, tap, throwError } from 'rxjs';
import { User } from './models';

@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly http = inject(HttpClient);
  readonly user = signal<User | null>(null);

  load() {
    return this.http.get<User>('/api/me').pipe(tap((user) => this.user.set(user)));
  }

  login(username: string, password: string) {
    const body = new HttpParams().set('username', username).set('password', password);
    return this.http.post('/api/login', body).pipe(switchMap(() => this.load()));
  }

  logout() {
    return this.http.post('/api/logout', null).pipe(tap(() => this.user.set(null)));
  }
}

export const signedIn: CanActivateFn = () => {
  const auth = inject(Auth);
  const login = inject(Router).parseUrl('/login');
  if (auth.user()) {
    return true;
  }
  return auth.load().pipe(
    map(() => true),
    catchError(() => of(login)),
  );
};

/** A session can end at any moment; send the person to sign in again when it does. */
export const sessionExpiry: HttpInterceptorFn = (request, next) => {
  const auth = inject(Auth);
  const router = inject(Router);
  return next(request).pipe(
    catchError((error: unknown) => {
      const expired =
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        !request.url.endsWith('/api/login');
      if (expired) {
        auth.user.set(null);
        router.navigateByUrl('/login');
      }
      return throwError(() => error);
    }),
  );
};
