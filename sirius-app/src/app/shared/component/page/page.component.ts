import {ChangeDetectionStrategy, Component, input} from '@angular/core';

/**
 * Page template: optional back button (`[pageBack]`, before the title), title (with `[pageTitleAside]` next to it,
 * e.g. a help button), optional subtitle,
 * actions (`[pageActions]`, stacked full width on mobile) and content in a centred column.
 */
@Component({
  selector: 'app-page',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mx-auto w-full" [class]="width()">
      <header class="mb-6 flex flex-col gap-4 md:flex-row md:items-end md:justify-between">
        <div class="min-w-0">
          <div class="flex items-center gap-2.5">
            <ng-content select="[pageBack]"/>
            <h1 class="text-[1.625rem] md:text-3xl font-extrabold tracking-tight leading-tight">{{ title() }}</h1>
            <ng-content select="[pageTitleAside]"/>
          </div>
          @if (subtitle()) {
            <p class="mt-1 text-muted-foreground">{{ subtitle() }}</p>
          }
        </div>
        <div class="flex flex-col sm:flex-row gap-2 empty:hidden">
          <ng-content select="[pageActions]"/>
        </div>
      </header>
      <ng-content/>
    </div>
  `
})
export class PageComponent {
  readonly title = input.required<string>();
  readonly subtitle = input<string>();
  /** Max width of the column (Tailwind class). */
  readonly width = input<string>('max-w-5xl');
}
