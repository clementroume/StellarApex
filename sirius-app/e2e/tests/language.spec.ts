import {expect, test} from '../support/fixtures';
import {authFile} from '../support/env';
import {tIn} from '../support/i18n';

// The second athlete of the box: no other journey reads its language
test.use({storageState: authFile('athlete2')});

test('switch the language to French, kept after a reload, then back to English', async ({page}) => {
  const language = page.locator('#languageSelect');
  const title = (lang: 'fr' | 'en') => page.getByText(tIn(lang, 'SETTINGS.LANGUAGE_TITLE'), {exact: true});

  await page.goto('/my-account/settings');
  await language.selectOption('en');
  await expect(title('en')).toBeVisible();

  try {
    await language.selectOption('fr');
    await expect(title('fr')).toBeVisible();

    // Stored in the account (Antares preference): still French after a reload
    await page.reload();
    await expect(language).toHaveValue('fr');
    await expect(title('fr')).toBeVisible();
  } finally {
    await page.goto('/my-account/settings');
    await language.selectOption('en');
    await expect(title('en')).toBeVisible();
    await page.reload();
    await expect(language).toHaveValue('en');
  }
});
