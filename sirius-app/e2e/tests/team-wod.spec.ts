import {asRole, expect, test} from '../support/fixtures';
import {t} from '../support/i18n';
import {expectScoreSaved} from '../support/scores';
import {openEditorTab, writeForTimeWod} from '../support/wods';

test('team WOD of 2 → the athlete logs with a teammate → one team row on the leaderboard', async ({browser}) => {
  const title = `E2E Team ${Date.now()}`;

  // --- The Owner writes a For Time WOD for teams of 2 ---
  const owner = await asRole(browser, 'owner');
  const ownerPage = await owner.newPage();
  await ownerPage.goto('/wods/new');
  await writeForTimeWod(ownerPage, ownerPage, title);
  await openEditorTab(ownerPage, 'team');
  await ownerPage.locator('#team-enabled').check();
  await ownerPage.locator('#team-size').selectOption({label: '2'});
  await ownerPage.locator('#quick-submit').click();
  await expect(ownerPage).toHaveURL(/\/wods\/\d+$/);
  const wodId = Number(ownerPage.url().split('/').pop());

  // --- The athlete logs the team's time and names the second athlete of the box ---
  const athlete = await asRole(browser, 'athlete');
  const page = await athlete.newPage();
  await page.goto(`/wods/${wodId}`);
  await page.getByRole('button', {name: t('SCORE.ACTIONS.LOG')}).first().click();
  const dialog = page.getByRole('dialog', {name: t('SCORE.TITLES.LOG')});
  const mate = dialog.locator('button.teammate', {hasText: /athlete2/i});
  await mate.click();
  await expect(mate).toHaveAttribute('aria-pressed', 'true');
  await dialog.getByRole('spinbutton', {name: t('SCORE.FIELDS.MINUTES')}).fill('6');
  await dialog.getByRole('spinbutton', {name: t('SCORE.FIELDS.SECONDS')}).fill('15');
  await dialog.getByRole('button', {name: t('GLOBAL.SAVE')}).click();
  await expectScoreSaved(page);

  // --- One row for the team, whoever reads it ---
  for (const reader of [ownerPage, page]) {
    await reader.goto(`/wods/${wodId}`);
    const rows = reader.getByRole('region', {name: t('SCORE.LEADERBOARD.TITLE')}).getByRole('listitem');
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText(/0?6:15/);
  }

  // The teammate finds the score among their own
  const teammate = await asRole(browser, 'athlete2');
  const matePage = await teammate.newPage();
  await matePage.goto(`/wods/${wodId}`);
  await expect(matePage.getByRole('region', {name: t('SCORE.LEADERBOARD.TITLE')}).getByRole('listitem')).toHaveCount(1);
  await expect(matePage.getByText(/0?6:15/).first()).toBeVisible();

  await owner.close();
  await athlete.close();
  await teammate.close();
});
