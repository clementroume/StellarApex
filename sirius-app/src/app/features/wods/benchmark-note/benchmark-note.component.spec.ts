import {ComponentFixture, TestBed} from '@angular/core/testing';
import {provideRouter} from '@angular/router';
import {provideTranslateService} from '@ngx-translate/core';
import {of, throwError} from 'rxjs';
import {vi} from 'vitest';
import {BenchmarkNoteComponent} from './benchmark-note.component';
import {WodService} from '../../../api/aldebaran/services/wod.service';

describe('BenchmarkNoteComponent', () => {
  let fixture: ComponentFixture<BenchmarkNoteComponent>;
  const getBenchmark = vi.fn().mockName('WodService.getBenchmark');

  async function render(id: number): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      imports: [BenchmarkNoteComponent],
      providers: [provideRouter([]), provideTranslateService(), {provide: WodService, useValue: {getBenchmark}}]
    });
    fixture = TestBed.createComponent(BenchmarkNoteComponent);
    fixture.componentRef.setInput('wodId', id);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement;
  }

  it('should link the public WOD the WOD reads as', async () => {
    getBenchmark.mockReturnValue(of({id: 139, title: 'Fran'}));
    const el = await render(842);
    expect(getBenchmark).toHaveBeenCalledWith(842, expect.anything());
    expect(el.querySelector('[data-slot="benchmark-note"] a')?.textContent).toContain('Fran');
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/wods/139');
  });

  it('should show nothing when it reads as none, or when Aldebaran fails', async () => {
    getBenchmark.mockReturnValue(of(null));
    expect((await render(1)).querySelector('[data-slot="benchmark-note"]')).toBeNull();
    TestBed.resetTestingModule();
    getBenchmark.mockReturnValue(throwError(() => new Error('503')));
    expect((await render(2)).querySelector('[data-slot="benchmark-note"]')).toBeNull();
  });
});
