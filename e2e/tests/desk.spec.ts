import { Browser, Page, expect, test } from '@playwright/test';

/** Each person gets a browser of their own, and any console error fails the test. */
const problems: string[] = [];
const contexts: import('@playwright/test').BrowserContext[] = [];

/**
 * A new form is in the page one frame before Angular connects its fields. Its submit button is
 * disabled by a binding, so a disabled button means the fields are ready for a very fast typist.
 */
async function ready(page: Page, submit: string) {
  await expect(page.getByRole('button', { name: submit })).toBeDisabled();
}

async function signIn(browser: Browser, username: string): Promise<Page> {
  const context = await browser.newContext();
  contexts.push(context);
  const page = await context.newPage();
  page.on('pageerror', (error) => problems.push(error.message));
  page.on('console', (message) => {
    // refused requests are expected (401 before sign-in, 404 and 409 in the tests)
    if (message.type() === 'error' && !message.text().startsWith('Failed to load resource')) {
      problems.push(message.text());
    }
  });
  await page.goto('/login');
  await ready(page, 'Sign in');
  await page.getByLabel('Username').fill(username);
  await page.getByLabel('Password').fill('demo-pass-1');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Tickets' })).toBeVisible();
  return page;
}

async function report(page: Page, title: string): Promise<string> {
  await page.getByRole('link', { name: 'New ticket' }).click();
  await ready(page, 'Create ticket');
  await page.getByLabel('Title').fill(title);
  await page.getByLabel('What happens?').fill('Steps to reproduce');
  await page.getByRole('button', { name: 'Create ticket' }).click();
  await expect(page.getByRole('heading', { name: title })).toBeVisible();
  return page.url();
}

async function say(page: Page, message: string, button: string) {
  await page.getByLabel('Message').fill(message);
  await page.getByRole('button', { name: button, exact: true }).click();
}

test.afterEach(async () => {
  await Promise.all(contexts.splice(0).map((context) => context.close()));
  expect(problems.splice(0)).toEqual([]);
});

test('a ticket goes from report to closed', async ({ browser }) => {
  const ana = await signIn(browser, 'ana');
  const url = await report(ana, `Screen flickers ${Date.now()}`);

  const carla = await signIn(browser, 'carla');
  await carla.goto(url); // a deep link must load the application, not a 404
  await carla.getByRole('button', { name: 'Start work' }).click();
  await expect(carla.getByTestId('status')).toHaveText('In progress');

  await carla.getByLabel('Internal note').check();
  await say(carla, 'Probably the cable again', 'Send');
  await expect(carla.getByText('Probably the cable again')).toBeVisible();

  await say(carla, 'Does it happen on battery too?', 'Ask requester and pause');
  await expect(carla.getByTestId('status')).toHaveText('Waiting');
  await expect(carla.getByText('Paused')).toBeVisible();

  await ana.reload();
  await expect(ana.getByText('Does it happen on battery too?')).toBeVisible();
  await expect(ana.getByText('Probably the cable again')).toHaveCount(0);
  await say(ana, 'Yes, always', 'Send');
  await expect(ana.getByTestId('status')).toHaveText('In progress');

  await carla.reload();
  await say(carla, 'Cable replaced', 'Resolve');
  await expect(carla.getByTestId('status')).toHaveText('Resolved');

  await ana.reload();
  await ana.getByRole('button', { name: 'Confirm and close' }).click();
  await expect(ana.getByTestId('status')).toHaveText('Closed');
  await expect(ana.getByLabel('Message')).toHaveCount(0);
});

test('two people acting on one ticket: the second is told, and keeps the draft', async ({ browser }) => {
  const ana = await signIn(browser, 'ana');
  const url = await report(ana, `Keyboard is dead ${Date.now()}`);
  const carla = await signIn(browser, 'carla');
  const diego = await signIn(browser, 'diego');
  await carla.goto(url);
  await diego.goto(url);
  await expect(diego.getByRole('button', { name: 'Start work' })).toBeVisible();
  await carla.getByRole('button', { name: 'Start work' }).click();
  await expect(carla.getByTestId('status')).toHaveText('In progress');

  await say(diego, 'I will look tomorrow', 'Start work');
  await expect(diego.getByRole('alert')).toContainText('Someone else changed this ticket');
  await expect(diego.getByTestId('status')).toHaveText('In progress');
  await expect(diego.getByLabel('Message')).toHaveValue('I will look tomorrow');
});

test('a manager assigns and reprioritises', async ({ browser }) => {
  const ana = await signIn(browser, 'ana');
  const url = await report(ana, `No sound ${Date.now()}`);
  const elena = await signIn(browser, 'elena');
  await elena.goto(url);
  await elena.getByLabel('Assign to').selectOption({ label: 'Diego (agent)' });
  await expect(elena.locator('dd', { hasText: 'Diego (agent)' })).toBeVisible();
  await elena.getByLabel('Priority').selectOption('P2');
  await expect(elena.locator('dd', { hasText: 'P2' })).toBeVisible();
});

test('another requester cannot open the ticket, and signing out ends the session', async ({ browser }) => {
  const ana = await signIn(browser, 'ana');
  const url = await report(ana, `Private matter ${Date.now()}`);
  const bruno = await signIn(browser, 'bruno');
  await expect(bruno.getByText('Private matter')).toHaveCount(0);
  await bruno.goto(url);
  await expect(bruno.getByRole('alert')).toContainText('No such ticket');

  await ana.getByRole('button', { name: 'Sign out' }).click();
  await expect(ana.getByRole('heading', { name: 'Sign in' })).toBeVisible();
  await ana.goto(url);
  await expect(ana.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('a wrong password says so', async ({ page }) => {
  await page.goto('/');
  await ready(page, 'Sign in');
  await page.getByLabel('Username').fill('ana');
  await page.getByLabel('Password').fill('not-it');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('alert')).toContainText('Wrong username or password');
});
