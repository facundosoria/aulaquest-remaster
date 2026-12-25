import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  GenericButton,
  GenericCallout,
  GenericCard,
  GenericInput,
  GenericTextarea,
  GenericTitle,
} from '@2026-p4-fe/ui';

import { I18nPort, TPipe } from '../../../core/i18n';
import { problemText } from '../../../core/monolith/problem-text';
import { MonolithConfigurationApi, Parameter, ParameterChange } from './configuration.api';

/**
 * Parameters in the monolith: a fixed list whose values can be changed, restored and traced. The
 * old catalog creates definitions per microservice, which the monolith does not have.
 */
@Component({
  selector: 'app-monolith-parameters',
  imports: [
    DatePipe,
    GenericButton,
    GenericCallout,
    GenericCard,
    GenericInput,
    GenericTextarea,
    GenericTitle,
    TPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './parameters.page.html',
  styleUrl: './admin-screens.css',
})
export class MonolithParametersPage {
  private readonly api = inject(MonolithConfigurationApi);
  private readonly i18n = inject(I18nPort);

  protected readonly parameters = signal<Parameter[]>([]);
  protected readonly editing = signal<Parameter | null>(null);
  protected readonly value = signal('');
  protected readonly reason = signal('');
  protected readonly history = signal<ParameterChange[]>([]);
  protected readonly busy = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly errorText = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected shown(value: unknown): string {
    return typeof value === 'string' ? value : JSON.stringify(value);
  }

  protected composite(parameter: Parameter): boolean {
    return parameter.valueType === 'OBJECT' || parameter.valueType === 'LIST';
  }

  protected open(parameter: Parameter): void {
    this.editing.set(parameter);
    this.value.set(
      this.composite(parameter)
        ? JSON.stringify(parameter.value, null, 2)
        : this.shown(parameter.value),
    );
    this.reason.set('');
    this.notice.set(null);
    this.errorText.set(null);
    this.history.set([]);
    this.api.history(parameter.key).subscribe({
      next: page => this.history.set(page.items),
      // Without the permission to write there is no history to read either.
      error: () => this.history.set([]),
    });
  }

  protected save(event: Event): void {
    event.preventDefault();
    const parameter = this.editing();
    if (!parameter || this.busy()) return;
    let value: unknown;
    try {
      value = this.read(parameter);
    } catch {
      this.errorText.set(this.i18n.t('auth.monolith.parameters.badValue'));
      return;
    }
    this.busy.set(true);
    this.errorText.set(null);
    this.api.changeParameter(parameter.key, value, this.reason()).subscribe(this.outcome('saved'));
  }

  protected restore(): void {
    const parameter = this.editing();
    if (!parameter || this.busy()) return;
    this.busy.set(true);
    this.errorText.set(null);
    this.api.restoreParameter(parameter.key).subscribe(this.outcome('restored'));
  }

  /** The text of the field as the type of the parameter. */
  private read(parameter: Parameter): unknown {
    const text = this.value().trim();
    if (parameter.valueType === 'TEXT') return text;
    return JSON.parse(text);
  }

  private outcome(done: string) {
    return {
      next: (saved: Parameter) => {
        this.busy.set(false);
        this.open(saved);
        this.notice.set(this.i18n.t(`auth.monolith.parameters.done.${done}`));
        this.load();
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.errorText.set(problemText(error, this.i18n));
      },
    };
  }

  private load(): void {
    this.api.parameters().subscribe({
      next: parameters => this.parameters.set(parameters),
      error: (error: unknown) => this.errorText.set(problemText(error, this.i18n)),
    });
  }
}
