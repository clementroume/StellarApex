import {PlanResponse, TrackResponse} from '../../../api/rigel/models/planning.model';

/** Translation key and parameters of a plan's limit ("3 cours / semaine", "Carte de 10 cours"...). */
export function planLimit(plan: Pick<PlanResponse, 'kind' | 'maxBookings'>): {key: string; params: {count: number}} {
  return {key: `PLANNING.PLANS.LIMIT.${plan.kind}`, params: {count: plan.maxBookings ?? 0}};
}

/** Names of the tracks a plan opens, or null when it opens every track. */
export function planTrackNames(plan: Pick<PlanResponse, 'trackIds'>, tracks: TrackResponse[]): string | null {
  if (plan.trackIds.length === 0) return null;
  return tracks.filter(t => plan.trackIds.includes(t.id)).map(t => t.name).join(', ') || null;
}
