import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Auth, sessionExpiry } from './auth';
import { MadridTimePipe, SlaLabelPipe } from './format';
import { TicketDetail } from './ticket-detail';
import { TicketView, User } from './models';

const carla: User = { id: 3, username: 'carla', displayName: 'Carla', role: 'AGENT' };

function ticket(version: number): TicketView {
  return {
    ticket: {
      id: 7,
      title: 'VPN',
      description: 'd',
      priority: 'P2',
      status: 'IN_PROGRESS',
      requester: 'Ana',
      assigneeId: 3,
      assignee: 'Carla',
      version,
      createdAt: '2027-02-01T08:00:00Z',
    },
    response: { state: 'MET', due: null },
    resolution: { state: 'OK', due: '2027-02-01T17:00:00Z' },
    actions: ['WAIT', 'RESOLVE'],
  };
}

describe('service desk', () => {
  let server: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionExpiry])),
        provideHttpClientTesting(),
      ],
    });
    server = TestBed.inject(HttpTestingController);
    TestBed.inject(Auth).user.set(carla);
  });

  afterEach(() => server.verify());

  async function openTicket() {
    const fixture = TestBed.createComponent(TicketDetail);
    fixture.componentRef.setInput('id', '7');
    fixture.detectChanges();
    server.expectOne('/api/tickets/7').flush(ticket(2));
    server.expectOne('/api/tickets/7/comments').flush([]);
    server.expectOne('/api/staff').flush([carla]);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;
    const type = (text: string) => {
      const box = page.querySelector('textarea')!;
      box.value = text;
      box.dispatchEvent(new Event('input'));
    };
    const click = async (label: string) => {
      const buttons = Array.from(page.querySelectorAll('button'));
      buttons.find((b) => b.textContent!.trim() === label)!.click();
      await fixture.whenStable();
    };
    return { fixture, page, type, click };
  }

  it('shows deadlines on the office clock', () => {
    expect(new MadridTimePipe().transform('2027-02-01T08:00:00Z')).toContain('09:00');
    expect(new MadridTimePipe().transform('2027-07-01T08:00:00Z')).toContain('10:00');
    expect(new SlaLabelPipe().transform({ state: 'BREACHED', due: null })).toBe('Missed');
  });

  it('asks for a message before resolving', async () => {
    const { page, click } = await openTicket();
    await click('Resolve');
    expect(page.textContent).toContain('Write a message to the requester first.');
  });

  it('never publishes a draft marked as internal through an action', async () => {
    const { page, type, click } = await openTicket();
    type('the customer is wrong');
    page.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    await click('Resolve');
    server.expectNone('/api/tickets/7/actions');
  });

  it('reloads after a conflict and keeps the draft', async () => {
    const { fixture, page, type, click } = await openTicket();
    type('Fixed it');
    await click('Resolve');
    const request = server.expectOne('/api/tickets/7/actions');
    expect(request.request.body).toEqual({ action: 'RESOLVE', version: 2, comment: 'Fixed it' });
    request.flush(
      { detail: 'Someone else changed this ticket.' },
      { status: 409, statusText: 'Conflict' },
    );
    server.expectOne('/api/tickets/7').flush(ticket(3));
    server.expectOne('/api/tickets/7/comments').flush([]);
    await fixture.whenStable();
    expect(page.textContent).toContain('Someone else changed this ticket.');
    expect(page.querySelector('textarea')!.value).toBe('Fixed it');
  });

  it('returns to sign in when the session has expired', () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl');
    TestBed.inject(Auth)
      .load()
      .subscribe({ error: () => undefined });
    server.expectOne('/api/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(TestBed.inject(Auth).user()).toBeNull();
    expect(navigate).toHaveBeenCalledWith('/login');
  });
});
