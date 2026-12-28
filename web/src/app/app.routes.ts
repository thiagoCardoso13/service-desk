import { Routes } from '@angular/router';
import { signedIn } from './auth';
import { Login } from './login';
import { NewTicket } from './new-ticket';
import { TicketDetail } from './ticket-detail';
import { TicketList } from './ticket-list';

export const routes: Routes = [
  { path: 'login', component: Login, title: 'Sign in · Service desk' },
  {
    path: 'tickets',
    component: TicketList,
    canActivate: [signedIn],
    title: 'Tickets · Service desk',
  },
  {
    path: 'tickets/new',
    component: NewTicket,
    canActivate: [signedIn],
    title: 'New ticket · Service desk',
  },
  {
    path: 'tickets/:id',
    component: TicketDetail,
    canActivate: [signedIn],
    title: 'Ticket · Service desk',
  },
  { path: '**', redirectTo: 'tickets' },
];
