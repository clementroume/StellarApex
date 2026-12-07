import {expect, Locator, Page} from '@playwright/test';
import {t} from './i18n';

/** A tab of the WOD editor (lot E): WOD, Movements, Team, Scaled, Advanced, Preview. */
export type EditorTab = 'wod' | 'movements' | 'team' | 'scaled' | 'advanced' | 'preview';

/** Opens a tab of the WOD editor shown in `scope` (the page, or a session block dialog); spartan brain sets the trigger id. */
export async function openEditorTab(scope: Page | Locator, tab: EditorTab): Promise<void> {
  await scope.locator(`#brn-tabs-label-${tab}`).click();
}

/**
 * Picks the movement of the editor's first line (Movements tab) and, when given, its reps. The option list
 * opens in an overlay of the page, outside a dialog scope.
 */
export async function writeFirstLine(page: Page, scope: Page | Locator, movement: string, reps?: string): Promise<void> {
  await openEditorTab(scope, 'movements');
  await scope.getByRole('combobox', {name: t('WOD.FIELDS.MOVEMENT')}).first().fill(movement);
  await page.getByRole('option', {name: new RegExp(`^${movement}\\b`)}).first().click();
  if (reps) {
    await scope.getByRole('textbox', {name: t('WOD.QUICK.REPS', {exact: true})}).first().fill(reps);
  }
}

/**
 * Writes a For Time › Once WOD (score: time) with a title and 10 Air Squats in the editor shown in `scope`,
 * without saving it.
 */
export async function writeForTimeWod(page: Page, scope: Page | Locator, title: string): Promise<void> {
  await openEditorTab(scope, 'wod');
  await scope.locator('#category-FOR_TIME').click();
  await scope.locator('#structure-SINGLE').click();
  await scope.locator('#quick-title').fill(title);
  await writeFirstLine(page, scope, 'Air Squat', '10');
}

/**
 * Writes a personal For Load › Sets WOD (sets × reps of one movement, optionally at a percentage of the 1RM)
 * from `/training/wods/new` and saves it; the page then shows the WOD.
 */
export async function createSetsWod(page: Page, o: {title: string; movement: string; sets: number; reps: number; percent?: number}): Promise<void> {
  await page.goto('/training/wods/new');
  await page.locator('#category-FOR_LOAD').click();
  await page.locator('#sets-count').fill(String(o.sets));
  await page.locator('#sets-reps').fill(String(o.reps));
  await page.locator('#quick-title').fill(o.title);
  await writeFirstLine(page, page, o.movement);
  if (o.percent != null) {
    await page.getByRole('spinbutton', {name: t('WOD.QUICK.PERCENT', {exact: true})}).first().fill(String(o.percent));
  }
  await page.locator('#quick-submit').click();
  await expect(page).toHaveURL(/\/wods\/\d+$/);
}

export interface BoxWodOptions {
  title: string;
  /** Competition WOD of the box (never public): staff verify the scores. */
  competition?: boolean;
  /** Official Scaled version: the movement done in place of the line (lot S, D154). */
  scaledMovement?: string;
}

/**
 * Creates a For Time / Time WOD of the box (`/wods/new`) with one movement and returns its id.
 * The signed-in user needs WOD_WRITE on the box (Owner): the editor targets the first writable box.
 */
export async function createBoxWod(page: Page, {title, competition = false, scaledMovement}: BoxWodOptions): Promise<number> {
  await page.goto('/wods/new');
  await writeForTimeWod(page, page, title);
  if (competition) {
    await openEditorTab(page, 'wod');
    await page.locator('#wod-competition').check();
  }
  if (scaledMovement) {
    await openEditorTab(page, 'scaled');
    await page.locator('#scaled-version').check();
    const panel = page.getByRole('tabpanel');
    await panel.getByRole('button', {name: t('WOD.SCALED.CHANGE')}).first().click();
    await panel.getByRole('combobox', {name: t('WOD.FIELDS.MOVEMENT')}).first().fill(scaledMovement);
    await page.getByRole('option', {name: new RegExp(`^${scaledMovement}\\b`)}).first().click();
  }

  await page.locator('#quick-submit').click();
  await expect(page).toHaveURL(/\/wods\/\d+$/);
  return Number(page.url().split('/').pop());
}
