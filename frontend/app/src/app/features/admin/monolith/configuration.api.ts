import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { skipErrorToast } from '../../../core/http';
import type { Page } from '../../../core/monolith/adapter';

export type ValueType = 'INTEGER' | 'DECIMAL' | 'BOOLEAN' | 'TEXT' | 'OBJECT' | 'LIST';

export interface Parameter {
  key: string;
  name: string;
  description: string;
  kind: 'SYSTEM' | 'COURSE';
  valueType: ValueType;
  editable: boolean;
  value: unknown;
  version: number;
}

export interface ParameterChange {
  version: number;
  value: unknown;
  reason: string | null;
  changedAt: string | null;
}

export interface Setting {
  key: string;
  name: string;
  value: unknown;
  version: number;
}

const PARAMETERS = '/api/v1/administration/parameters';
const SETTINGS = '/api/v1/administration/settings';

/** Parameters and settings of the organization. Each screen explains its own errors. */
@Injectable({ providedIn: 'root' })
export class MonolithConfigurationApi {
  private readonly http = inject(HttpClient);

  parameters(): Observable<Parameter[]> {
    return this.http.get<Parameter[]>(PARAMETERS, { context: skipErrorToast() });
  }

  changeParameter(key: string, value: unknown, reason: string): Observable<Parameter> {
    return this.http.put<Parameter>(
      `${PARAMETERS}/${key}`,
      { value, reason: reason.trim() || null },
      { context: skipErrorToast() },
    );
  }

  restoreParameter(key: string): Observable<Parameter> {
    return this.http.delete<Parameter>(`${PARAMETERS}/${key}`, { context: skipErrorToast() });
  }

  history(key: string): Observable<Page<ParameterChange>> {
    return this.http.get<Page<ParameterChange>>(`${PARAMETERS}/${key}/history`, {
      context: skipErrorToast(),
    });
  }

  settings(): Observable<Setting[]> {
    return this.http.get<Setting[]>(SETTINGS, { context: skipErrorToast() });
  }

  changeSetting(key: string, value: unknown): Observable<Setting> {
    return this.http.put<Setting>(`${SETTINGS}/${key}`, { value }, { context: skipErrorToast() });
  }
}
