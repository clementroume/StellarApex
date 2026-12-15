import {ChangeDetectionStrategy, Component, computed, inject, OnInit, signal} from '@angular/core';
import {NgTemplateOutlet} from '@angular/common';
import {RouterLink} from '@angular/router';
import {TranslatePipe, TranslateService} from '@ngx-translate/core';
import {HlmBadge} from '@spartan-ng/helm/badge';
import {HlmButton} from '@spartan-ng/helm/button';
import {HlmSpinner} from '@spartan-ng/helm/spinner';
import {HlmTextarea} from '@spartan-ng/helm/textarea';
import {BalanceExclusion, UncountedLine, UncountedReason} from '../../../api/aldebaran/models/balance.model';
import {BalanceService} from '../../../api/aldebaran/services/balance.service';
import {NotificationService} from '../../../core/services/notification.service';
import {PageComponent} from '../../../shared/component/page/page.component';

/**
 * Admin › Balance control (D121 rule 5, D126): every WOD line that counts nothing in the weekly
 * balance, an unreadable text or a unit without the value of one set in the catalog, to fix in the
 * WOD or in the catalog. A line that counts nothing on purpose is validated as an exclusion with a
 * note (D316): it leaves the lines to check for a folded section, and can come back. A button marks
 * every stored week to rebuild and rebuilds the records after a catalog change made outside the forms
 * (a migration).
 */
@Component({
  selector: 'app-admin-balance',
  standalone: true,
  imports: [NgTemplateOutlet, RouterLink, TranslatePipe, HlmBadge, HlmButton, HlmSpinner, HlmTextarea, PageComponent],
  templateUrl: './admin-balance.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush
})
export class AdminBalanceComponent implements OnInit {
  // --- INJECTIONS ---
  private readonly balanceService = inject(BalanceService);
  private readonly notificationService = inject(NotificationService);
  private readonly translate = inject(TranslateService);

  // --- STATE (SIGNALS & VARIABLES) ---
  readonly lines = signal<UncountedLine[]>([]);
  readonly isLoading = signal(true);
  readonly failed = signal(false);
  readonly isRecomputing = signal(false);
  readonly reason = signal<UncountedReason | null>(null);
  readonly reasons: UncountedReason[] = ['UNREADABLE', 'NO_SET_VALUE'];
  /** The line whose exclusion note is being written. */
  readonly editing = signal<number | null>(null);
  readonly note = signal('');
  readonly isSaving = signal(false);

  // --- COMPUTED STATE ---
  readonly lang = computed(() => this.translate.currentLang() ?? this.translate.fallbackLang() ?? 'en');
  /** The lines still to check: the counters only count them. */
  readonly toCheck = computed(() => this.lines().filter(l => !l.exclusion));
  readonly excluded = computed(() => this.lines().filter(l => !!l.exclusion));
  readonly counts = computed(() => {
    const counts: Record<UncountedReason, number> = {UNREADABLE: 0, NO_SET_VALUE: 0};
    for (const l of this.toCheck()) counts[l.reason]++;
    return counts;
  });
  readonly shown = computed(() => {
    const reason = this.reason();
    return reason ? this.toCheck().filter(l => l.reason === reason) : this.toCheck();
  });

  // --- LIFECYCLE ---
  ngOnInit(): void {
    this.balanceService.getUncountedLines().subscribe({
      next: lines => {
        this.lines.set(lines);
        this.isLoading.set(false);
      },
      error: () => {
        this.failed.set(true);
        this.isLoading.set(false);
      }
    });
  }

  // --- ACTIONS & EVENTS ---
  recompute(): void {
    this.isRecomputing.set(true);
    this.balanceService.recomputeAll().subscribe({
      next: () => {
        this.isRecomputing.set(false);
        this.notificationService.showSuccess(this.translate.instant('ADMIN.BALANCE.RECOMPUTED'));
      },
      error: () => {
        this.isRecomputing.set(false);
        this.notificationService.showError(this.translate.instant('ADMIN.BALANCE.RECOMPUTE_ERROR'));
      }
    });
  }

  pickReason(reason: UncountedReason | null): void {
    this.reason.set(this.reason() === reason ? null : reason);
  }

  startExclusion(line: UncountedLine): void {
    this.editing.set(line.wodMovementId);
    this.note.set('');
  }

  cancelExclusion(): void {
    this.editing.set(null);
  }

  saveExclusion(line: UncountedLine): void {
    const note = this.note().trim();
    if (!note) return;
    this.isSaving.set(true);
    this.balanceService.excludeLine(line.wodMovementId, note).subscribe({
      next: exclusion => {
        this.replace(line, exclusion);
        this.editing.set(null);
        this.isSaving.set(false);
        this.notificationService.showSuccess(this.translate.instant('ADMIN.BALANCE.EXCLUDED'));
      },
      error: () => {
        this.isSaving.set(false);
        this.notificationService.showError(this.translate.instant('ADMIN.BALANCE.EXCLUDE_ERROR'));
      }
    });
  }

  withdrawExclusion(line: UncountedLine): void {
    this.isSaving.set(true);
    this.balanceService.includeLine(line.wodMovementId).subscribe({
      next: () => {
        this.replace(line, null);
        this.isSaving.set(false);
        this.notificationService.showSuccess(this.translate.instant('ADMIN.BALANCE.INCLUDED'));
      },
      error: () => {
        this.isSaving.set(false);
        this.notificationService.showError(this.translate.instant('ADMIN.BALANCE.INCLUDE_ERROR'));
      }
    });
  }

  // --- HELPERS ---
  exclusionDate(line: UncountedLine): string {
    return line.exclusion ? new Date(line.exclusion.at).toLocaleDateString(this.lang(), {day: 'numeric', month: 'short', year: 'numeric'}) : '';
  }

  private replace(line: UncountedLine, exclusion: BalanceExclusion | null): void {
    this.lines.update(lines => lines.map(l => l.wodMovementId === line.wodMovementId ? {...l, exclusion} : l));
  }
}
