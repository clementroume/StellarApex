import {Page} from '@playwright/test';
import {asRole, expect, test} from '../support/fixtures';
import {t} from '../support/i18n';

/*
 * Lot F (Rigel): the Owner (MANAGE_SCHEDULE) creates a track and a one-off class tomorrow; the athlete
 * books it from the planning and finds it in their bookings; a Coach of any role sees who is booked,
 * removes the athlete and adds them back; the athlete cancels. Attendance and the journal it pushes
 * need a started class: covered by Rigel and Aldebaran's integration tests and checked by hand on
 * the demo planning, not here (a journey cannot wait for a class to start).
 * Each project books at its own time so the desktop and mobile runs never overlap (409 CLASS_OVERLAP).
 */
test('Owner creates a class → athlete books it → Coach manages the booking → athlete cancels', async ({browser}, testInfo) => {
  const stamp = Date.now();
  const trackName = `E2E track ${stamp}`;
  const start = testInfo.project.name === 'mobile' ? '05:30' : '05:00';

  // --- Owner: a track, then a one-off class tomorrow (the form's default day) ---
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
  await owner.locator('[data-slot="slot-start"]').fill(start);
  await owner.locator('[data-slot="slot-save"]').click();
  await expect(owner.getByText(t('PLANNING.MESSAGES.CLASS_CREATED'))).toBeVisible();
  await ownerCtx.close();

  // --- Athlete (phone-sized on "mobile"): books it on tomorrow's day of the planning ---
  const athleteCtx = await asRole(browser, 'athlete');
  const athlete = await athleteCtx.newPage();
  await athlete.goto('/box/schedule');
  await openTomorrow(athlete);
  const row = athlete.locator('[data-slot="class"]', {hasText: trackName});
  await row.getByRole('button', {name: t('PLANNING.ACTIONS.BOOK', {exact: true})}).click();
  await expect(row.getByText(t('PLANNING.BOOKED', {exact: true}))).toBeVisible();
  const href = await row.getByRole('link').getAttribute('href');
  const classId = /\/classes\/(\d+)/.exec(href ?? '')?.[1];
  expect(classId).toBeTruthy();

  await athlete.locator('[data-slot="tab-mine"]').click();
  await expect(athlete.locator('[data-slot="upcoming"]').getByText(trackName)).toBeVisible();

  // --- Coach (judge, no MANAGE_SCHEDULE): sees who is booked, removes the athlete, adds them back ---
  const judgeCtx = await asRole(browser, 'judge');
  const judge = await judgeCtx.newPage();
  await judge.goto(`/box/schedule/classes/${classId}`);
  const booked = judge.locator('[data-slot="booked"]');
  await expect(booked.locator('[data-slot="booking"]')).toHaveCount(1);
  await expect(booked).toContainText(/e2e\.athlete\b/i);
  // A coach without MANAGE_SCHEDULE cannot change or cancel the class
  await expect(judge.locator('[data-slot="cancel-class"]')).toHaveCount(0);
  await booked.getByRole('button', {name: t('PLANNING.ACTIONS.REMOVE_MEMBER', {exact: true})}).click();
  await expect(booked.locator('[data-slot="booking"]')).toHaveCount(0);

  await judge.locator('[data-slot="add-member"]').click();
  const select = judge.locator('[data-slot="add-form"] select');
  const athleteOption = (await select.locator('option', {hasText: /e2e\.athlete\b/i}).textContent())?.trim() ?? '';
  await select.selectOption({label: athleteOption});
  await judge.locator('[data-slot="add-form"]').getByRole('button', {name: t('PLANNING.ACTIONS.ADD', {exact: true})}).click();
  await expect(booked.locator('[data-slot="booking"]')).toHaveCount(1);
  await judgeCtx.close();

  // --- Athlete: the booking added by the coach shows; they cancel it ---
  await athlete.reload();
  await athlete.locator('[data-slot="tab-mine"]').click();
  const upcoming = athlete.locator('[data-slot="upcoming"] li', {hasText: trackName});
  await upcoming.getByRole('button', {name: t('PLANNING.ACTIONS.CANCEL_BOOKING', {exact: true})}).click();
  await expect(athlete.locator('[data-slot="upcoming"]').getByText(trackName)).toHaveCount(0);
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
