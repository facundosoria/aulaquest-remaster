import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  GenericButton,
  GenericCallout,
  GenericCard,
  GenericInput,
  GenericSelect,
  GenericTitle,
} from '@2026-p4-fe/ui';

import { I18nPort, TPipe } from '../../../core/i18n';
import { problemText } from '../../../core/monolith/problem-text';
import { MonolithConfigurationApi, Setting } from './configuration.api';

const CHOICES: Readonly<Record<string, readonly string[]>> = {
  'SYS-01': ['es', 'en', 'pt'],
  'SYS-09': ['donut', 'bar', 'bar-horizontal', 'table'],
};
const LIMITS = 'SYS-05';
const IMAGES: Readonly<Record<string, string>> = {
  'SYS-07': 'image/svg+xml,image/png,image/webp',
  'SYS-08': 'image/svg+xml,image/png,image/webp,image/x-icon',
};

/**
 * The settings of the organization in the monolith. The old screen also handles git, mascot and
 * trusted devices, which it does not have.
 */
/** What an input shows of a value: nothing for what is not a plain one. */
const shown = (value: unknown): string =>
  typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean'
    ? String(value)
    : '';

@Component({
  selector: 'app-monolith-settings',
  imports: [
    GenericButton,
    GenericCallout,
    GenericCard,
    GenericInput,
    GenericSelect,
    GenericTitle,
    TPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './settings.page.html',
  styleUrl: './admin-screens.css',
})
export class MonolithSettingsPage {
  private readonly api = inject(MonolithConfigurationApi);
  private readonly i18n = inject(I18nPort);

  protected readonly limitFields = ['min_days', 'default_days', 'max_days'];
  protected readonly settings = signal<Setting[]>([]);
  private readonly edits = signal<Record<string, unknown>>({});
  protected readonly busy = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly errorText = signal<string | null>(null);

  constructor() {
    this.api.settings().subscribe({
      next: settings => this.settings.set(settings),
      error: (error: unknown) => this.errorText.set(problemText(error, this.i18n)),
    });
  }

  protected kind(setting: Setting): 'choice' | 'limits' | 'image' | 'text' {
    if (CHOICES[setting.key]) return 'choice';
    if (setting.key === LIMITS) return 'limits';
    return IMAGES[setting.key] ? 'image' : 'text';
  }

  protected options(setting: Setting) {
    return CHOICES[setting.key].map(value => ({ value, label: value }));
  }

  protected accepted(setting: Setting): string {
    return IMAGES[setting.key];
  }

  protected current(setting: Setting): unknown {
    const edits = this.edits();
    return setting.key in edits ? edits[setting.key] : setting.value;
  }

  protected text(setting: Setting): string {
    return shown(this.current(setting));
  }

  protected limit(setting: Setting, field: string): string {
    return shown((this.current(setting) as Record<string, unknown>)[field]);
  }

  protected edit(setting: Setting, value: unknown): void {
    this.edits.update(edits => ({ ...edits, [setting.key]: value }));
  }

  protected editLimit(setting: Setting, field: string, value: string): void {
    this.edit(setting, {
      ...(this.current(setting) as object),
      // What is not a whole number travels as written, and the monolith says why it is refused.
      [field]: /^\d+$/.test(value) ? Number(value) : value,
    });
  }

  protected pick(setting: Setting, event: Event): void {
    const file = (event.target as HTMLInputElement).files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => this.edit(setting, reader.result);
    reader.readAsDataURL(file);
  }

  protected save(setting: Setting): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.notice.set(null);
    this.errorText.set(null);
    this.api.changeSetting(setting.key, this.current(setting)).subscribe({
      next: saved => {
        this.busy.set(false);
        this.settings.update(all => all.map(one => (one.key === saved.key ? saved : one)));
        this.notice.set(this.i18n.t('auth.monolith.settings.saved', { name: saved.name }));
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.errorText.set(problemText(error, this.i18n));
      },
    });
  }
}
