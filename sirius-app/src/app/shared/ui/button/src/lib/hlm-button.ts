import { Directive, input, signal } from '@angular/core';
import { BrnButton } from '@spartan-ng/brain/button';
import { classes } from '@spartan-ng/helm/utils';
import { cva, type VariantProps } from 'class-variance-authority';
import type { ClassValue } from 'clsx';
import { injectBrnButtonConfig } from './hlm-button.token';

export const buttonVariants = cva(
	"focus-visible:border-ring focus-visible:ring-ring/50 data-[matches-spartan-invalid=true]:ring-destructive/20 dark:data-[matches-spartan-invalid=true]:ring-destructive/40 data-[matches-spartan-invalid=true]:border-destructive dark:data-[matches-spartan-invalid=true]:border-destructive/50 rounded-full border border-transparent bg-clip-padding text-sm font-semibold focus-visible:ring-3 active:not-aria-[haspopup]:translate-y-px data-[matches-spartan-invalid=true]:ring-3 [&_ng-icon:not([class*='text-'])]:text-[length:--spacing(4)] group/button inline-flex shrink-0 items-center justify-center whitespace-nowrap transition-all outline-none select-none data-disabled:pointer-events-none data-disabled:opacity-50 [&_ng-icon]:pointer-events-none [&_ng-icon]:shrink-0",
	{
		variants: {
			variant: {
				default: 'bg-primary text-primary-foreground shadow-[0_8px_18px_-10px_var(--color-primary)] hover:bg-primary/85',
				/* Lagon "soft": a card-coloured raised button for secondary actions */
				outline: 'bg-card text-foreground shadow-card hover:shadow-lift aria-expanded:bg-muted aria-expanded:text-foreground',
				secondary: 'bg-track text-foreground aria-expanded:bg-track aria-expanded:text-foreground hover:bg-[color-mix(in_oklch,var(--color-track),var(--foreground)_6%)]',
				ghost: 'hover:bg-track hover:text-foreground aria-expanded:bg-track aria-expanded:text-foreground',
				destructive: 'bg-destructive/10 hover:bg-destructive/20 focus-visible:ring-destructive/20 dark:focus-visible:ring-destructive/40 dark:bg-destructive/20 text-destructive focus-visible:border-destructive/40 dark:hover:bg-destructive/30',
				link: 'text-primary underline-offset-4 hover:underline',
				/* Lagon choice tile, inside a `choice-track` (lot U, D225): the active one is the thumb */
				choice: 'rounded-xl text-foreground/75 hover:bg-card/55 hover:text-foreground aria-pressed:bg-thumb aria-pressed:text-selected-content aria-pressed:border-selected aria-pressed:font-bold aria-pressed:shadow-thumb aria-selected:bg-thumb aria-selected:text-selected-content aria-selected:border-selected aria-selected:font-bold aria-selected:shadow-thumb aria-[current=page]:bg-thumb aria-[current=page]:text-selected-content aria-[current=page]:border-selected aria-[current=page]:font-bold aria-[current=page]:shadow-thumb aria-checked:bg-thumb aria-checked:text-selected-content aria-checked:border-selected aria-checked:font-bold aria-checked:shadow-thumb',
				/* Lagon filter pill (many options or counts, D213) */
				chip: 'bg-card text-foreground/80 shadow-xs hover:text-foreground aria-pressed:bg-thumb aria-pressed:text-selected-content aria-pressed:border-selected aria-pressed:font-bold aria-pressed:shadow-thumb aria-selected:bg-thumb aria-selected:text-selected-content aria-selected:border-selected aria-selected:font-bold aria-selected:shadow-thumb aria-[current=page]:bg-thumb aria-[current=page]:text-selected-content aria-[current=page]:border-selected aria-[current=page]:font-bold aria-[current=page]:shadow-thumb',
			},
			size: {
				default: 'h-10 gap-1.5 px-4 in-data-[slot=button-group]:rounded-md has-data-[icon=inline-end]:pr-2 has-data-[icon=inline-start]:pl-2',
				xs: "h-6 gap-1 px-2 text-xs in-data-[slot=button-group]:rounded-md has-data-[icon=inline-end]:pr-1.5 has-data-[icon=inline-start]:pl-1.5 [&_ng-icon:not([class*='text-'])]:text-[length:--spacing(3)]",
				sm: 'h-8 gap-1 px-3 in-data-[slot=button-group]:rounded-md has-data-[icon=inline-end]:pr-1.5 has-data-[icon=inline-start]:pl-1.5',
				lg: 'h-12 gap-1.5 px-5 text-[0.95rem] has-data-[icon=inline-end]:pr-2 has-data-[icon=inline-start]:pl-2',
				icon: 'size-10',
				'icon-xs': "size-6 in-data-[slot=button-group]:rounded-md [&_ng-icon:not([class*='text-'])]:text-[length:--spacing(3)]",
				'icon-sm': 'size-8 in-data-[slot=button-group]:rounded-md',
				'icon-lg': 'size-12',
			},
		},
		defaultVariants: {
			variant: 'default',
			size: 'default',
		},
	},
);

export type ButtonVariants = VariantProps<typeof buttonVariants>;

@Directive({
	selector: 'button[hlmBtn], a[hlmBtn]',
	exportAs: 'hlmBtn',
	hostDirectives: [{ directive: BrnButton, inputs: ['disabled'] }],
	host: { 'data-slot': 'button' },
})
export class HlmButton {
	private readonly _config = injectBrnButtonConfig();

	private readonly _additionalClasses = signal<ClassValue>('');

	public readonly variant = input<ButtonVariants['variant']>(this._config.variant);

	public readonly size = input<ButtonVariants['size']>(this._config.size);

	constructor() {
		classes(() => [buttonVariants({ variant: this.variant(), size: this.size() }), this._additionalClasses()]);
	}

	setClass(classes: string): void {
		this._additionalClasses.set(classes);
	}
}
