import {ChangeDetectionStrategy, Component, inject, input} from '@angular/core';
import {HttpContext} from '@angular/common/http';
import {toObservable, toSignal} from '@angular/core/rxjs-interop';
import {RouterLink} from '@angular/router';
import {TranslatePipe} from '@ngx-translate/core';
import {defer, of} from 'rxjs';
import {catchError, switchMap} from 'rxjs/operators';
import {WodService} from '../../../api/aldebaran/services/wod.service';
import {BYPASS_LOADER} from '../../../core/interceptors/loading.interceptor';

/**
 * « C'est Fran » (A12, D320): the public WOD a WOD reads as, told by Aldebaran (same structure, loads, heights and
 * distances within 10 %). Nothing shown when it reads as none; its scores stay on its own WOD.
 */
@Component({
  selector: 'app-benchmark-note',
  imports: [RouterLink, TranslatePipe],
  template: `
    @if (benchmark(); as b) {
      <p class="rounded-2xl bg-primary/10 px-4 py-3 text-sm" data-slot="benchmark-note" role="status">
        {{ 'WOD.BENCHMARK.IS' | translate }}
        <a [routerLink]="['/wods', b.id]" class="font-semibold text-primary hover:underline">{{ b.title }}</a>
        <span class="text-muted-foreground"> · {{ 'WOD.BENCHMARK.SCORES_HERE' | translate }}</span>
      </p>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class BenchmarkNoteComponent {
  // --- INJECTIONS ---
  private readonly wodService = inject(WodService);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly wodId = input.required<number>();
  protected readonly benchmark = toSignal(toObservable(this.wodId).pipe(
    switchMap(id => defer(() => this.wodService.getBenchmark(id, new HttpContext().set(BYPASS_LOADER, true)))
      .pipe(catchError(() => of(null))))
  ), {initialValue: null});
}
