import {Page} from '@playwright/test';
import {asRole, expect, test} from '../support/fixtures';
import {t} from '../support/i18n';

/*
 * Lot G (Rigel, D292): the Owner creates a class of one place tomorrow; the Coach (judge) books it; the
 * athlete finds it full and joins the waitlist; the Coach cancels and the place goes to the athlete at
 * once (promotion after the commit), who finds it among their bookings as obtained from the waitlist, and
 * in the bell (Antares notification, opening the class).
 * The E2E Box keeps no cancellation deadline, so the cancellation is never late.
 * Each project uses its own time so the desktop and mobile runs never overlap (409 CLASS_OVERLAP).
 */
test('Coach holds the only place → athlete waits → Coach cancels → athlete gets the place', async ({browser}, testInfo) => {
  const stamp = Date.now();
  const trackName = `E2E waitlist ${stamp}`;
  const start = testInfo.project.name === 'mobile' ? '06:30' : '06:00';

  // --- Owner: a track, then a one-off class of one place tomorrow ---
  const ownerCtx = await asRole(browser, 'owner');
  const owner = await ownerCtx.newPage();
  await owner.goto('/box/schedule/manage');
  await owner.locator('[data-slot="new-track"]').click();
  await owner.locator('[data-slot="track-name"]').fill(trackName);
  await owner.locator('[data-slot="track-form"]').getByRole('button', {name: t('GLOBAL.SAVE', {exact: true})}).click();
  await expect(owner.locator('[data-slot="tracks"]').getByText(trackName)).toBeVisible();

  await owner.locator('[data-slot="one-off"]').click();
  const form = owner.locator('[data-slot="slot-form"]');
  await form.getByRole('combobox', {name: t('PLANNING.FIELDS.TRACK', {exact: true})}).selectOption({label: trackName});
  await form.getByRole('spinbutton', {name: t('PLANNING.FIELDS.DURATION', {exact: true})}).fill('15');
  await form.getByRole('spinbutton', {name: t('PLANNING.FIELDS.CAPACITY', {exact: true})}).fill('1');
  await owner.locator('[data-slot="slot-start"]').fill(start);
  await owner.locator('[data-slot="slot-save"]').click();
  await expect(owner.getByText(t('PLANNING.MESSAGES.CLASS_CREATED'))).toBeVisible();
  await ownerCtx.close();

  // --- Coach (a member like any other): books the only place ---
  const judgeCtx = await asRole(browser, 'judge');
  const judge = await judgeCtx.newPage();
  await judge.goto('/box/schedule');
  await openTomorrow(judge);
  const judgeRow = judge.locator('[data-slot="class"]', {hasText: trackName});
  await judgeRow.getByRole('button', {name: t('PLANNING.ACTIONS.BOOK', {exact: true})}).click();
  await expect(judgeRow.locator('[data-slot="booked"]')).toBeVisible();

  // --- Athlete (phone-sized on "mobile"): the class is full, they join the waitlist ---
  const athleteCtx = await asRole(browser, 'athlete');
  const athlete = await athleteCtx.newPage();
  await athlete.goto('/box/schedule');
  await openTomorrow(athlete);
  const row = athlete.locator('[data-slot="class"]', {hasText: trackName});
  await row.locator('[data-slot="join-waitlist"]').click();
  await expect(row.locator('[data-slot="waiting"]')).toHaveText(t('PLANNING.WAITLIST.POSITION'));
  await expect(row.locator('[data-slot="waiting"]')).toContainText('1');

  // --- Coach: cancels, the place goes to the first in line ---
  await judgeRow.getByRole('button', {name: t('PLANNING.ACTIONS.CANCEL_BOOKING', {exact: true})}).click();
  await expect(judgeRow.locator('[data-slot="booked"]')).toHaveCount(0);
  await judgeCtx.close();

  // --- Athlete: booked, the place came from the waitlist ---
  await athlete.reload();
  await openTomorrow(athlete);
  await expect(row.locator('[data-slot="booked"]')).toBeVisible();
  await athlete.locator('[data-slot="tab-mine"]').click();
  const upcoming = athlete.locator('[data-slot="upcoming"] li', {hasText: trackName});
  await expect(upcoming).toContainText(t('PLANNING.WAITLIST.PROMOTED'));
  await upcoming.getByRole('button', {name: t('PLANNING.ACTIONS.CANCEL_BOOKING', {exact: true})}).click();
  await expect(athlete.locator('[data-slot="upcoming"]').getByText(trackName)).toHaveCount(0);

  // --- Athlete: the bell tells the place obtained (Rigel → Antares, D296) and opens the class ---
  const notice = athlete.getByRole('dialog').getByRole('button', {name: new RegExp(trackName)});
  await expect(async () => {
    const bell = athlete.locator('[data-slot="notification-bell"]');
    if ((await bell.getAttribute('aria-expanded')) === 'true') await bell.click();
    await bell.click();
    await expect(notice).toBeVisible({timeout: 2_000});
  }).toPass({timeout: 20_000});
  await notice.click();
  await expect(athlete).toHaveURL(/\/box\/schedule\/classes\/\d+$/);
  await athleteCtx.close();
});

/** Opens tomorrow's day in the planning (next week first when tomorrow is a Monday). */
async function openTomorrow(page: Page): Promise<void> {
  const tomorrow = new Date();
  tomorrow.setDate(tomorrow.getDate() + 1);
  if (tomorrow.getDay() === 1) {
    await page.getByRole('button', {name: t('SESSION.WEEK.NEXT', {exact: true})}).click();
  }
  await page.locator('[data-slot="days"] button').filter({hasText: new RegExp(`\\D${tomorrow.getDate()}\\s*$`)}).click();
}
