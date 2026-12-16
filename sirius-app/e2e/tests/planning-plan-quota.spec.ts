import {Page} from '@playwright/test';
import {asRole, expect, test} from '../support/fixtures';
import {t} from '../support/i18n';

/*
 * Lot G (Rigel, D294-D295): the Owner creates a pack of one class and gives it to the athlete over two days;
 * two classes are created on those days; the athlete books the first, the second is refused (plan used up).
 * The pack only covers those two days, so the athlete books freely everywhere else (other journeys book
 * tomorrow); each project uses its own days and name so the desktop and mobile runs never meet.
 */
test('Owner gives a one-class pack → athlete books one class → the second is refused', async ({browser}, testInfo) => {
  const project = testInfo.project.name === 'mobile' ? 'mobile' : 'desktop';
  const offset = project === 'mobile' ? 4 : 2;
  const [first, second] = [isoDay(offset), isoDay(offset + 1)];
  const stamp = Date.now();
  const planName = `E2E quota ${project} ${stamp}`;
  const trackName = `E2E quota ${project} ${stamp}`;

  // --- Owner: the plan (My box › Settings) and a track with a class on each day ---
  const ownerCtx = await asRole(browser, 'owner');
  const owner = await ownerCtx.newPage();
  await owner.goto('/box/settings');
  const plans = owner.locator('[data-slot="plans"]');
  await plans.locator('[data-slot="new-plan"]').click();
  await plans.locator('[data-slot="plan-name"]').fill(planName);
  await plans.getByRole('button', {name: t('PLANNING.PLANS.KINDS.PACK', {exact: true})}).click();
  await plans.locator('[data-slot="plan-max"]').fill('1');
  await plans.locator('[data-slot="plan-save"]').click();
  await expect(plans.locator('[data-slot="plan"]', {hasText: planName})).toBeVisible();

  await owner.goto('/box/schedule/manage');
  await owner.locator('[data-slot="new-track"]').click();
  await owner.locator('[data-slot="track-name"]').fill(trackName);
  await owner.locator('[data-slot="track-form"]').getByRole('button', {name: t('GLOBAL.SAVE', {exact: true})}).click();
  await expect(owner.locator('[data-slot="tracks"]').getByText(trackName)).toBeVisible();
  for (const day of [first, second]) {
    await owner.locator('[data-slot="one-off"]').click();
    const form = owner.locator('[data-slot="slot-form"]');
    await form.getByRole('combobox', {name: t('PLANNING.FIELDS.TRACK', {exact: true})}).selectOption({label: trackName});
    await owner.locator('[data-slot="slot-date"]').fill(day);
    await form.getByRole('spinbutton', {name: t('PLANNING.FIELDS.DURATION', {exact: true})}).fill('15');
    await owner.locator('[data-slot="slot-start"]').fill('07:00');
    await owner.locator('[data-slot="slot-save"]').click();
    await expect(owner.getByText(t('PLANNING.MESSAGES.CLASS_CREATED')).first()).toBeVisible();
  }

  // --- Owner: gives the pack to the athlete over the two days (My box › Members) ---
  await owner.goto('/box/members');
  const member = owner.locator('[data-slot="member"]', {hasText: /e2e\.athlete\b/i});
  await member.locator('[data-slot="member-plans-toggle"]').click();
  const editor = member.locator('[data-slot="member-plans"]');
  // A run stopped halfway leaves its plan on the same days (refused as overlapping): delete it first
  await expect(editor.locator('[data-slot="member-plan"]').or(editor.getByText(t('PLANNING.PLANS.MEMBER_NONE'))).first())
    .toBeVisible();
  const leftovers = editor.locator('[data-slot="member-plan"]', {hasText: `E2E quota ${project} `})
    .filter({hasNotText: planName});
  while (await leftovers.count() > 0) {
    const before = await leftovers.count();
    await leftovers.first().getByRole('button', {name: t('GLOBAL.DELETE', {exact: true})}).click();
    await expect(leftovers).toHaveCount(before - 1);
  }
  const give = editor.locator('[data-slot="give-plan"]');
  await give.getByRole('combobox', {name: t('PLANNING.PLANS.PLAN', {exact: true})}).selectOption({label: planName});
  await give.getByLabel(t('PLANNING.PLANS.FROM', {exact: true})).fill(first);
  await give.getByLabel(t('PLANNING.PLANS.UNTIL_REQUIRED', {exact: true})).fill(second);
  await give.getByRole('button', {name: t('PLANNING.PLANS.GIVE', {exact: true})}).click();
  await expect(editor.locator('[data-slot="member-plan"]', {hasText: planName})).toBeVisible();

  // --- Athlete: books the first class, the second is refused ---
  const athleteCtx = await asRole(browser, 'athlete');
  const athlete = await athleteCtx.newPage();
  await athlete.goto('/box/schedule');
  await openDay(athlete, first);
  const firstRow = athlete.locator('[data-slot="class"]', {hasText: trackName});
  await firstRow.getByRole('button', {name: t('PLANNING.ACTIONS.BOOK', {exact: true})}).click();
  await expect(firstRow.locator('[data-slot="booked"]')).toBeVisible();
  await openDay(athlete, second);
  const secondRow = athlete.locator('[data-slot="class"]', {hasText: trackName});
  await expect(secondRow.locator('[data-slot="plan-refusal"]')).toHaveText(t('PLANNING.PLAN_REFUSAL.QUOTA_REACHED.SHORT'));
  await expect(secondRow.getByRole('button', {name: t('PLANNING.ACTIONS.BOOK', {exact: true})})).toHaveCount(0);

  // --- Clean up: the athlete cancels, the Owner deletes the plan given and the plan ---
  await athlete.goto('/box/schedule');
  await openDay(athlete, first);
  await firstRow.getByRole('button', {name: t('PLANNING.ACTIONS.CANCEL_BOOKING', {exact: true})}).click();
  await expect(firstRow.locator('[data-slot="booked"]')).toHaveCount(0);
  await athleteCtx.close();
  await editor.locator('[data-slot="member-plan"]', {hasText: planName})
    .getByRole('button', {name: t('GLOBAL.DELETE', {exact: true})}).click();
  await expect(editor.locator('[data-slot="member-plan"]', {hasText: planName})).toHaveCount(0);
  await owner.goto('/box/settings');
  await plans.locator('[data-slot="plan"]', {hasText: planName}).getByRole('button', {name: t('GLOBAL.DELETE', {exact: true})}).click();
  await owner.getByRole('alertdialog').getByRole('button', {name: t('GLOBAL.DELETE', {exact: true})}).click();
  await expect(plans.locator('[data-slot="plan"]', {hasText: planName})).toHaveCount(0);
  await ownerCtx.close();
});

/** A local day `days` from today (yyyy-MM-dd). */
function isoDay(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Opens a day of the planning from the current week (moving to the next week when needed). */
async function openDay(page: Page, day: string): Promise<void> {
  const target = new Date(`${day}T12:00:00`);
  await expect(page.locator('[data-slot="days"] button').first()).toBeVisible();
  const days = page.locator('[data-slot="days"] button').filter({hasText: new RegExp(`\\D${target.getDate()}\\s*$`)});
  for (let i = 0; i < 2 && await days.count() === 0; i++) {
    // Wait for the next week to show before counting again: a second click would skip it
    const firstDay = page.locator('[data-slot="days"] button').first();
    const shown = (await firstDay.textContent()) ?? '';
    await page.getByRole('button', {name: t('SESSION.WEEK.NEXT', {exact: true})}).click();
    await expect(firstDay).not.toHaveText(shown);
  }
  await days.click();
}
