import {asRole, expect, test} from '../support/fixtures';
import {t} from '../support/i18n';
import {createBoxSession} from '../support/sessions';
import {openEditorTab, writeForTimeWod} from '../support/wods';

test('Programmer of a virtual program: WOD and session without team or competition, seen by its athlete', async ({browser}) => {
  const stamp = Date.now();
  const wodTitle = `E2E Prog WOD ${stamp}`;
  const programmer = await asRole(browser, 'programmer');
  const page = await programmer.newPage();

  // --- A WOD of the program: no team, no competition offered ---
  await page.goto('/wods/new');
  await writeForTimeWod(page, page, wodTitle);
  await expect(page.locator('#wod-competition')).toHaveCount(0);
  await expect(page.locator('#brn-tabs-label-team')).toHaveCount(0);
  await openEditorTab(page, 'wod');
  await page.locator('#quick-submit').click();
  await expect(page).toHaveURL(/\/wods\/\d+$/);

  // --- A session of the program borrowing it, no competition block offered ---
  await page.goto('/box/sessions/new');
  await expect(page.getByRole('checkbox', {name: t('SESSION.FORM.COMPETITION')})).toHaveCount(0);
  const sessionId = await createBoxSession(page, {
    title: `E2E Prog Session ${stamp}`, writtenWodTitle: `E2E Prog Skill ${stamp}`, borrowedWodTitle: wodTitle
  });

  // --- The program's athlete reads the session and its WOD ---
  const athlete = await asRole(browser, 'progAthlete');
  const athletePage = await athlete.newPage();
  await athletePage.goto(`/box/sessions/${sessionId}`);
  await expect(athletePage.getByRole('heading', {name: `E2E Prog Session ${stamp}`})).toBeVisible();
  await expect(athletePage.getByText(`E2E Prog Skill ${stamp}`)).toBeVisible();
  await expect(athletePage.getByText(wodTitle).first()).toBeVisible();

  await programmer.close();
  await athlete.close();
});
