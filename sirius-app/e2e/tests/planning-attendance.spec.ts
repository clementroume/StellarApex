import {asRole, expect, test} from '../support/fixtures';
import {t} from '../support/i18n';

/*
 * Lot G (Rigel, D298): a coach of the box opens the attendance from the schedule, finds the athlete among the
 * members and opens their planning sheet. Reads only: the fixture box may have no past class, so the journey
 * checks the members (always listed) rather than figures.
 */
test('Coach opens the attendance → finds the athlete → opens their planning sheet', async ({browser}) => {
  const ctx = await asRole(browser, 'judge');
  const page = await ctx.newPage();
  await page.goto('/box/schedule');
  await page.locator('[data-slot="stats-link"]').click();
  await expect(page).toHaveURL(/\/box\/schedule\/stats$/);
  await expect(page.getByRole('heading', {name: t('PLANNING.STATS.MEMBERS', {exact: true})})).toBeVisible();

  const athlete = page.locator('[data-slot="members"] a', {hasText: /e2e\.athlete\b/i});
  await expect(athlete).toBeVisible();
  await athlete.click();
  await expect(page).toHaveURL(/\/box\/schedule\/members\/\d+\?gym=\d+$/);
  await expect(page.getByRole('heading', {name: t('PLANNING.MISSED.TITLE', {exact: true})})).toBeVisible();
  await expect(page.locator('[data-slot="sheet-plan"]')).toBeVisible();
  await ctx.close();
});
