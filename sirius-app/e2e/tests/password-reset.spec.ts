import {expect, test} from '../support/fixtures';
import {fixturePassword, RESET_EMAIL} from '../support/env';
import {t} from '../support/i18n';
import {clearMail, firstLink, sirius, waitForMail} from '../support/mailpit';

test.use({storageState: {cookies: [], origins: []}});

test('forgotten password → link by e-mail (Mailpit) → new password → sign in', async ({page}, testInfo) => {
  test.skip(testInfo.project.name !== 'desktop', 'one reset per run (Antares throttles them per address and IP)');
  // The account of this journey only (no gym); its password is set back to the fixture one, so the next run
  // and the seeder find it unchanged
  const password = fixturePassword();
  await clearMail(RESET_EMAIL);

  await page.goto('/auth/login');
  await page.getByRole('link', {name: t('LOGIN.FORGOT_PASSWORD')}).click();
  await expect(page).toHaveURL(/\/auth\/forgot-password/);
  await page.locator('#forgot-email').fill(RESET_EMAIL);
  await page.getByRole('button', {name: t('FORGOT_PASSWORD.SUBMIT')}).click();
  await expect(page.getByText(t('FORGOT_PASSWORD.SENT_HINT'))).toBeVisible();

  const mail = await waitForMail(RESET_EMAIL);
  await page.goto(sirius(firstLink(mail, 'reset-password')));
  await expect(page.getByRole('heading', {name: t('RESET_PASSWORD.TITLE')})).toBeVisible();
  await page.locator('#reset-password').fill(password);
  await page.locator('#reset-confirmation').fill(password);
  await page.getByRole('button', {name: t('RESET_PASSWORD.SUBMIT')}).click();
  await expect(page).toHaveURL(/\/auth\/login/);

  // The link is single-use
  await page.goto(sirius(firstLink(mail, 'reset-password')));
  await page.locator('#reset-password').fill(password);
  await page.locator('#reset-confirmation').fill(password);
  await page.getByRole('button', {name: t('RESET_PASSWORD.SUBMIT')}).click();
  await expect(page).not.toHaveURL(/\/auth\/login/);

  await page.goto('/auth/login');
  await page.locator('#login-email').fill(RESET_EMAIL);
  await page.locator('#login-password').fill(password);
  await page.getByRole('button', {name: t('LOGIN.SIGN_IN')}).click();
  await expect(page).not.toHaveURL(/\/auth\//);
});
