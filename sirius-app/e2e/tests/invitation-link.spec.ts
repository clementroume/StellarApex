import {asRole, expect, test} from '../support/fixtures';
import {BOX_NAME} from '../support/env';
import {t} from '../support/i18n';
import {firstLink, sirius, waitForMail} from '../support/mailpit';

// A registration: desktop project only (Antares throttles them per IP), signed out
test.use({storageState: {cookies: [], origins: []}});

test('invitation link of the box → sign up → verify → the box comes pre-filled → request waits for the staff', async ({page, browser}, testInfo) => {
  test.skip(testInfo.project.name !== 'desktop', 'one registration per journey and run');
  const stamp = Date.now();
  const email = `e2e+${stamp}@test.local`; // pattern purged by e2e/cleanup
  const password = `E2e-${stamp}-Pw`;

  // --- The Owner copies the invitation link from the box settings ---
  const owner = await asRole(browser, 'owner');
  const ownerPage = await owner.newPage();
  await ownerPage.goto('/box/settings');
  const invite = sirius(await ownerPage.locator('#settings-invite').inputValue());
  expect(invite).toMatch(/^\/join\?gym=\d+&code=/);

  // --- Signed out, the link leads to the sign-in page, then to the registration, keeping the invitation ---
  await page.goto(invite);
  await expect(page).toHaveURL(/\/auth\/login/);
  await page.getByRole('link', {name: t('LOGIN.NO_ACCOUNT')}).click();
  await page.locator('#register-first-name').fill(`E2E${stamp}`);
  await page.locator('#register-last-name').fill('Invited');
  await page.locator('#register-email').fill(email);
  await page.locator('#register-password').fill(password);
  await page.locator('#register-confirmation').fill(password);
  await page.getByRole('button', {name: t('REGISTER.SIGN_UP')}).click();

  try {
    // Back on the invitation: the box and its code are already filled in
    await expect(page).toHaveURL(/\/my-account\/gyms\/join/);
    const form = page.locator('[data-slot=join-form]');
    await expect(form.getByText(t('JOIN_GYM.INVITATION'))).toBeVisible();
    await expect(form.getByText(BOX_NAME)).toBeVisible();
    await expect(page.locator('#enrollment-code')).not.toHaveValue('');

    // --- E-mail verified, the invitation opens again and the request is sent ---
    const mail = await waitForMail(email);
    await page.goto(sirius(firstLink(mail, 'verify-email')));
    await expect(page.getByRole('heading', {name: t('VERIFY_EMAIL.VERIFIED_TITLE')})).toBeVisible();
    await page.goto(invite);
    await expect(page.locator('[data-slot=join-form]').getByText(t('JOIN_GYM.INVITATION'))).toBeVisible();
    await page.getByRole('button', {name: t('JOIN_GYM.SUBMIT'), exact: true}).click();
    await expect(page.getByText(t('JOIN_GYM.REQUESTED'))).toBeVisible();

    // The box has no auto-subscription: the request waits for its staff
    await ownerPage.goto('/box/members');
    const row = ownerPage.locator('[data-slot=member]', {hasText: email});
    await expect(row.getByText(t('GYM.STATUS.PENDING'))).toBeVisible();
  } finally {
    await owner.close();
    await page.goto('/my-account/settings');
    if (await page.waitForURL(/\/(auth\/login|my-account\/settings)/).then(() => page.url().includes('/auth/login'))) {
      await page.locator('#login-email').fill(email);
      await page.locator('#login-password').fill(password);
      await page.getByRole('button', {name: t('LOGIN.SIGN_IN')}).click();
      await expect(page).toHaveURL(/\/my-account\/settings/);
    }
    await page.getByRole('button', {name: t('SETTINGS.DELETE_ACCOUNT_BTN')}).click();
    await page.getByRole('button', {name: t('SETTINGS.DELETE_MODAL_CONFIRM')}).click();
    await expect(page).toHaveURL(/\/auth\//);
  }
});
