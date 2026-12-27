import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import { mkdir } from 'node:fs/promises';
import { resolve } from 'node:path';

const password = 'relay acceptance test password';

async function signIn(page: Page) {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: /Set up Relay|Sign in to Relay/ })).toBeVisible();
  if (await page.getByRole('heading', { name: 'Set up Relay' }).isVisible()) {
    await page.getByLabel('Setup token').fill('relay-browser-test-setup-token-only');
    await page.getByLabel('Owner password').fill(password);
    await page.getByRole('button', { name: 'Create owner account' }).click();
  }
  await expect(page.getByRole('heading', { name: 'Sign in to Relay' })).toBeVisible();
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Development host' })).toBeVisible();
}

test('owner can use a real terminal and resume after disconnect', async ({ page }, testInfo) => {
  const unexpected: string[] = [];
  page.on('pageerror', error => unexpected.push(error.message));
  page.on('console', message => { if (message.type() === 'error') unexpected.push(message.text()); });
  await signIn(page);
  const nav = page.getByRole('navigation', { name: 'Primary' });
  await expect(nav.getByRole('link')).toHaveCount(4);
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Skip to content' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('main')).toBeFocused();
  await page.getByRole('button', { name: 'New terminal' }).click();
  await page.getByRole('textbox', { name: 'Terminal name' }).fill('Build shell');
  await page.getByRole('button', { name: 'Start terminal' }).click();
  await expect(page.getByText('Connected', { exact: true })).toBeVisible();

  const terminal = page.getByRole('textbox', { name: 'Terminal input' });
  const screen = page.locator('.xterm-rows');
  async function command(line: string) {
    await terminal.focus();
    await page.keyboard.insertText(line);
    await page.keyboard.press('Enter');
  }
  await command('export RELAY_DEMO=running; printf "\\n%s\\n" "relay-$RELAY_DEMO"');
  await expect(screen).toContainText('relay-running');
  await expect(screen).toBeVisible();
  expect(await screen.evaluate(rows => {
    const text = [...rows.children].find(row => row.textContent?.includes('relay-running'));
    if (!text) return false;
    const { left, top, height } = text.getBoundingClientRect();
    return !!document.elementFromPoint(left + 4, top + height / 2)?.closest('.xterm-screen');
  })).toBe(true);
  await expect(page.getByRole('group', { name: 'Terminal controls' })).toBeVisible();
  await page.getByRole('button', { name: 'Ctrl', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Ctrl', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await page.keyboard.press('c');
  await expect(page.getByRole('button', { name: 'Ctrl', exact: true })).toHaveAttribute('aria-pressed', 'false');

  if (process.env.RELAY_SCREENSHOTS && (!process.env.RELAY_SCREENSHOT_PROJECT
      || process.env.RELAY_SCREENSHOT_PROJECT === testInfo.project.name)) {
    await mkdir(process.env.RELAY_SCREENSHOTS, { recursive: true });
    await command(`PS1='relay$ '; clear; printf '%s\\n' 'Relay workspace' 'Terminal attached. Remote process is running.'`);
    await expect(screen).toContainText('Remote process is running.');
    await page.screenshot({ path: resolve(process.env.RELAY_SCREENSHOTS, `${testInfo.project.name}.png`) });
  }

  await nav.getByRole('link', { name: 'Resources' }).click();
  await expect(page.getByRole('heading', { name: 'Host capabilities' })).toBeVisible();
  await nav.getByRole('link', { name: 'Settings' }).click();
  await page.getByLabel('Language').selectOption('ru');
  await expect(page.getByRole('heading', { name: 'Настройки', exact: true })).toBeVisible();
  await page.getByRole('navigation', { name: 'Основная навигация' }).getByRole('link', { name: 'Сеансы' }).click();
  await expect(page.getByText('Подключено', { exact: true })).toBeVisible();
  await expect(screen).toContainText('relay-running');
  await expect(page.getByRole('textbox', { name: 'Ввод в терминале' })).toBeAttached();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(await page.evaluate(() => innerWidth));
  await page.getByRole('navigation', { name: 'Основная навигация' }).getByRole('link', { name: 'Настройки' }).click();
  await page.getByLabel('Язык').selectOption('en');
  await page.getByLabel('Appearance').selectOption('light');
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  await nav.getByRole('link', { name: 'Sessions' }).click();
  await expect(page.getByText('Connected', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Disconnect' }).click();
  await expect(page.getByText('Shell left running on the host.')).toBeVisible();
  await page.getByRole('button', { name: 'Reconnect' }).click();
  await expect(page.getByText('Connected', { exact: true })).toBeVisible();
  await command('printf "\\n%s\\n" "resumed-$RELAY_DEMO"');
  await expect(screen).toContainText('resumed-running');

  if (testInfo.project.name === 'mobile') {
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(await page.evaluate(() => innerWidth));
    const navigation = await nav.boundingBox();
    expect(navigation?.width).toBeGreaterThan(300);
    await page.setViewportSize({ width: 844, height: 390 });
    await expect(page.getByRole('group', { name: 'Terminal controls' })).toBeInViewport();
    await expect(page.getByRole('button', { name: 'Escape' })).toBeInViewport();
  }
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(await page.evaluate(() => innerWidth));

  await page.getByRole('button', { name: 'End terminal' }).click();
  const confirmation = page.getByRole('dialog');
  await expect(confirmation).toBeVisible();
  await expect(confirmation.getByRole('button', { name: 'Cancel' })).toBeFocused();
  await confirmation.getByRole('button', { name: 'End terminal' }).click();
  await expect(page.getByText('No terminal open')).toBeVisible();
  await nav.getByRole('link', { name: 'Settings' }).click();
  await page.getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { name: 'Sign in to Relay' })).toBeVisible();
  expect(unexpected).toEqual([]);
});

test('language can be selected before sign-in and survives reload', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: /Set up Relay|Sign in to Relay/ })).toBeVisible();
  const setup = await page.getByRole('heading', { name: 'Set up Relay' }).isVisible();
  const heading = setup ? 'Настройка Relay' : 'Вход в Relay';
  await page.getByLabel('Language').selectOption('ru');
  await expect(page.getByRole('heading', { name: heading })).toBeVisible();
  await expect(page.getByLabel(setup ? 'Токен настройки' : 'Пароль', { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.locator('html')).toHaveAttribute('lang', 'ru');
  await expect(page.getByRole('heading', { name: heading })).toBeVisible();
  await expect(page.getByLabel('Язык')).toHaveValue('ru');
});

test('a project exposes real Git changes and opens a terminal in its folder', async ({ page }, testInfo) => {
  await signIn(page);
  await page.getByRole('button', { name: 'Add project' }).click();
  await page.getByRole('textbox', { name: 'Repository path' }).fill('Demo');
  await page.getByRole('button', { name: 'Save project' }).click();
  await expect(page.getByText('main', { exact: true })).toBeVisible();
  await page.getByRole('searchbox', { name: 'Filter files' }).fill('missing.txt');
  await expect(page.getByText('No files match your filter.')).toBeVisible();
  await page.getByRole('searchbox', { name: 'Filter files' }).clear();
  await page.getByRole('button', { name: /app\.txt/ }).click();
  await expect(page.locator('.git-diff')).toContainText('+Build: preview');
  await page.getByRole('button', { name: 'Staged', exact: true }).click();
  await expect(page.getByText('No changes in this view.')).toBeVisible();
  await page.getByRole('button', { name: 'Working tree' }).click();
  await expect(page.locator('.git-diff')).toContainText('+Build: preview');
  if (process.env.RELAY_PROJECT_SCREENSHOTS) {
    await mkdir(process.env.RELAY_PROJECT_SCREENSHOTS, { recursive: true });
    await page.screenshot({ path: resolve(process.env.RELAY_PROJECT_SCREENSHOTS, `${testInfo.project.name}.png`) });
  }
  await page.getByRole('button', { name: 'Open project terminal' }).click();
  await page.getByRole('button', { name: 'Start terminal' }).click();
  await expect(page.getByText('Connected', { exact: true })).toBeVisible();
  await page.getByRole('textbox', { name: 'Terminal input' }).focus();
  await page.keyboard.insertText('printf "\\nFOLDER:%s\\n" "${PWD##*/}"');
  await page.keyboard.press('Enter');
  await expect(page.locator('.xterm-rows')).toContainText('FOLDER:Demo');
  await page.getByRole('button', { name: 'End terminal' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'End terminal' }).click();
  await page.getByRole('navigation', { name: 'Primary' }).getByRole('link', { name: 'Workspace' }).click();
  await page.getByRole('button', { name: 'Remove project' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Remove project' }).click();
  await expect(page.getByText('No saved projects.')).toBeVisible();
});

test('offline reload uses only the public PWA shell', async ({ page, context }) => {
  await signIn(page);
  await page.waitForFunction(() => navigator.serviceWorker.controller !== null);
  const paths = await page.evaluate(async () => {
    const names = await caches.keys();
    const cache = await caches.open(names.find(name => name.startsWith('relay-shell-'))!);
    return (await cache.keys()).map(request => new URL(request.url).pathname);
  });
  expect(paths).toContain('/');
  expect(paths).toContain('/manifest.webmanifest');
  expect(paths.every(path => !path.startsWith('/api/') && !path.startsWith('/ws/'))).toBe(true);
  await context.setOffline(true);
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Relay is offline' })).toBeVisible();
  await context.setOffline(false);
  await expect(page.getByRole('heading', { name: 'Development host' })).toBeVisible();
});
