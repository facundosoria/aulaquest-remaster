import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { skipErrorToast } from '../../../core/http';

/** The published terms of an organization; `version` is `null` while there is no text. */
export interface CurrentTerms {
  version: number | null;
  content?: string;
}

/** A cohort that has the student on its list and waits for the confirmation. */
export interface AvailableCohort {
  cohortId: string;
  name: string;
  startDate: string;
  endDate: string;
  invitationCode: string;
  studentNumber: string | null;
}

export interface OwnEnrollment {
  id: string;
  cohortId: string;
  status: 'PENDING' | 'VALIDATED' | (string & {});
  studentNumber: string;
}

const AUTH = '/api/v1/auth';
const COURSES = '/api/v1/courses';

/** Calls of the account screens that only the monolith has; every screen explains its errors. */
@Injectable({ providedIn: 'root' })
export class MonolithAccountsApi {
  private readonly http = inject(HttpClient);

  currentTerms(organization: string): Observable<CurrentTerms> {
    return this.http.get<CurrentTerms>(`${AUTH}/terms`, {
      params: { organization },
      context: skipErrorToast(),
    });
  }

  activate(body: { token: string; password: string; termsVersion?: number }): Observable<void> {
    return this.http.post<void>(`${AUTH}/activation`, body, { context: skipErrorToast() });
  }

  register(body: {
    organization: string;
    invitationCode: string;
    email: string;
  }): Observable<void> {
    return this.http.post<void>(`${AUTH}/registration`, body, { context: skipErrorToast() });
  }

  availableCohorts(): Observable<AvailableCohort[]> {
    return this.http.get<AvailableCohort[]>(`${COURSES}/enrollments/available`, {
      context: skipErrorToast(),
    });
  }

  ownEnrollments(): Observable<OwnEnrollment[]> {
    return this.http.get<OwnEnrollment[]>(`${COURSES}/enrollments/me`, {
      context: skipErrorToast(),
    });
  }

  enroll(invitationCode: string, studentNumber: string | null): Observable<OwnEnrollment> {
    return this.http.post<OwnEnrollment>(
      `${COURSES}/enrollments`,
      { invitationCode, studentNumber },
      { context: skipErrorToast() },
    );
  }
}
