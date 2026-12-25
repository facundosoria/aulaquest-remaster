import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import {
  introFacts,
  IntroRules,
} from '../../../features/courses/data-access/challenge-intro-facts';
import { ChallengeIntro } from '../../../features/courses/data-access/challenge-intro.service';
import { adapterInterceptor } from '../monolith.interceptor';
import { ATTEMPT_OPENING_ROUTES } from './attempt-opening.adapter';

describe('challenge introduction adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(ATTEMPT_OPENING_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('says the free attempts left, not an unlimited number of them', () => {
    let intro: ChallengeIntro | undefined;
    http
      .get<ChallengeIntro>('/api/engine-challenge/courses/co/challenges/ch/intro')
      .subscribe(body => (intro = body));
    // What a student gets: no `retries`.
    backend.expectOne('/api/v1/challenges/challenges/ch').flush({ id: 'ch', freeAttemptsLeft: 3 });
    backend
      .expectOne('/api/v1/challenges/cohorts/co/results/me')
      .flush([{ challengeId: 'ch', status: 'PASSED' }]);

    const rules = { retries: null, isExam: false, livesPolicy: undefined, timeLimitMinutes: null };
    const fact = introFacts(intro!, key => key, rules as unknown as IntroRules, String).find(
      f => f.key === 'attempts',
    );

    expect(fact).toEqual({ key: 'attempts', label: 'facts.freeLeft', value: '3' });
    expect(intro?.alreadyPassed).toBe(true);
  });
});
