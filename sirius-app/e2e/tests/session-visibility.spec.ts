import {Page} from '@playwright/test';
import {asRole, expect, test} from '../support/fixtures';
import {BOX_NAME} from '../support/env';
import {t} from '../support/i18n';
import {createBoxSession} from '../support/sessions';
import {createBoxWod} from '../support/wods';

/**
 * Tomorrow in the box's time zone (yyyy-MM-dd): Aldebaran judges "the day of" there, whatever the machine running
 * the journey. The zone comes from the box's session settings, read as its Owner.
 */
async function tomorrowInBox(page: Page): Promise<string> {
  const me = await (await page.request.get('/antares/users/me')).json() as {memberships: {gymId: number; gymName: string}[]};
  const gymId = me.memberships.find(m => m.gymName === BOX_NAME)!.gymId;
  const {timeZone} = await (await page.request.get(`/aldebaran/gyms/${gymId}/session-settings`)).json() as {timeZone: string};
  return new Intl.DateTimeFormat('en-CA', {timeZone, year: 'numeric', month: '2-digit', day: '2-digit'})
    .format(new Date(Date.now() + 24 * 3600 * 1000));
}

test('session of tomorrow: "the day of" then "after" hide its content from the athlete, never from the staff', async ({browser}) => {
  const stamp = Date.now();
  const owner = await asRole(browser, 'owner');
  const ownerPage = await owner.newPage();
  const wodTitle = `E2E Hidden WOD ${stamp}`;
  await createBoxWod(ownerPage, {title: wodTitle});
  const sessionId = await createBoxSession(ownerPage, {
    title: `E2E Visibility ${stamp}`, writtenWodTitle: `E2E Hidden Skill ${stamp}`, borrowedWodTitle: wodTitle,
    date: await tomorrowInBox(ownerPage), visibility: 'DAY_OF'
  });

  const athlete = await asRole(browser, 'athlete');
  const athletePage = await athlete.newPage();
  const judge = await asRole(browser, 'judge');
  const judgePage = await judge.newPage();
  const url = `/box/sessions/${sessionId}`;

  const expectHidden = async () => {
    await athletePage.goto(url);
    await expect(athletePage.locator('#content-hidden')).toBeVisible();
    await expect(athletePage.getByText(`E2E Hidden Skill ${stamp}`)).toHaveCount(0);
  };
  const expectStaffSees = async () => {
    await judgePage.goto(url);
    await expect(judgePage.getByText(`E2E Hidden Skill ${stamp}`)).toBeVisible();
    await expect(judgePage.locator('#content-hidden')).toHaveCount(0);
  };

  // "The day of": the athlete sees the frame of tomorrow's session, not its content
  await expectHidden();
  await expectStaffSees();

  // "After": still hidden until the session ends
  await ownerPage.goto(url);
  await ownerPage.locator('#edit-visibility').click();
  await ownerPage.locator('#visibility-policy').selectOption('AFTER');
  await ownerPage.getByRole('alertdialog').getByRole('button', {name: t('GLOBAL.SAVE')}).click();
  await expect(ownerPage.locator('#visibility-badge')).toHaveText(t('SESSION.POLICIES.AFTER.LABEL'));
  await expectHidden();
  await expectStaffSees();

  await owner.close();
  await athlete.close();
  await judge.close();
});
