import { HttpParams } from '@angular/common/http';
import { Observable, forkJoin, map, of, switchMap, throwError } from 'rxjs';

import { onSessionReset } from '../../auth/session-reset';
import type { AdapterRoute, Monolith, OldRequest, Page } from '../adapter';

const API = '/api/v1/community';
const OLD = '/api/community';

interface Author {
  id: string;
  firstNames: string | null;
  lastNames: string | null;
}

interface Comment {
  id: string;
  postId: string;
  answerId: string | null;
  author: Author;
  body: string;
  hidden: boolean;
  createdAt: string;
}

interface Post {
  id: string;
  cohortId: string;
  forumId: string;
  title: string;
  body: string;
  tags: string[];
  author: Author;
  status: 'OPEN' | 'CLOSED' | 'LOCKED';
  hidden: boolean;
  validated: boolean;
  acceptedAnswerId: string | null;
  score: number;
  myVote: number;
  answersCount: number;
  createdAt: string;
  updatedAt: string;
  comments: Comment[];
}

interface Answer {
  id: string;
  postId: string;
  author: Author;
  body: string;
  hidden: boolean;
  validated: boolean;
  accepted: boolean;
  score: number;
  myVote: number;
  createdAt: string;
  updatedAt: string;
  comments: Comment[];
}

interface Summary {
  id: string;
  forumId: string;
  title: string;
  excerpt: string;
  tags: string[];
  author: Author;
  status: string;
  score: number;
  answersCount: number;
  accepted: boolean;
  validated: boolean;
  hidden: boolean;
  createdAt: string;
}

interface Community {
  cohortId: string;
  name: string;
  readOnly: boolean;
  myRole: 'MODERATOR' | 'MEMBER' | 'READ_ONLY_STAFF';
  can: { post: boolean; moderate: boolean; manageForums: boolean; viewModeration: boolean };
}

interface Forum {
  id: string;
  cohortId: string;
  title: string;
  description: string | null;
  displayOrder: number;
  archived: boolean;
  createdAt: string;
}

const ROLES = {
  MODERATOR: 'PROFESSOR',
  MEMBER: 'STUDENT',
  READ_ONLY_STAFF: 'PROFESSOR_READ_ONLY',
} as const;

/** The monolith has no route to read one answer: accepting needs the post of the answer. */
const postOfAnswer = new Map<string, string>();
onSessionReset(() => postOfAnswer.clear());

function author({ id, firstNames, lastNames }: Author) {
  const name = `${firstNames ?? ''} ${lastNames ?? ''}`.trim();
  return { userId: id, displayName: name, avatarUrl: null };
}

const tag = (name: string) => ({ id: name, name, slug: name, normalizedName: name, usageCount: 0 });

function comment(c: Comment) {
  return {
    id: c.id,
    postId: c.postId,
    answerId: c.answerId,
    authorUserId: c.author.id,
    author: author(c.author),
    contentText: c.body,
    contentFormat: 'MARKDOWN',
    attachments: [],
    isHidden: c.hidden,
    isDeleted: false,
    createdAt: c.createdAt,
  };
}

function answer(a: Answer) {
  postOfAnswer.set(a.id, a.postId);
  return {
    id: a.id,
    postId: a.postId,
    authorUserId: a.author.id,
    author: author(a.author),
    contentMarkdown: a.body,
    contentFormat: 'MARKDOWN',
    score: a.score,
    upvotesCount: 0,
    downvotesCount: 0,
    myVote: a.myVote,
    isAccepted: a.accepted,
    isTeacherValidated: a.validated,
    isHidden: a.hidden,
    isDeleted: false,
    createdAt: a.createdAt,
    updatedAt: a.updatedAt,
    comments: a.comments.map(comment),
    attachments: [],
  };
}

/** The old status also said whether the question had answers; the monolith says it apart. */
function status(current: string, hidden: boolean, accepted: boolean, answers: number): string {
  if (hidden) return 'HIDDEN';
  if (current !== 'OPEN') return current;
  if (accepted) return 'SOLVED';
  return answers > 0 ? 'ANSWERED' : 'OPEN';
}

function thread(monolith: Monolith, postId: string, query: HttpParams): Observable<unknown> {
  const page = Number(query.get('page') ?? 0);
  const size = Number(query.get('size') ?? 50);
  return forkJoin({
    post: monolith.get<Post>(`${API}/posts/${postId}`),
    answers: monolith.get<Page<Answer>>(`${API}/posts/${postId}/answers`, { page, size }),
  }).pipe(
    map(({ post, answers }) => ({
      id: post.id,
      cohortId: post.cohortId,
      forumId: post.forumId,
      authorUserId: post.author.id,
      author: author(post.author),
      postType: 'QUESTION',
      title: post.title,
      contentMarkdown: post.body,
      contentFormat: 'MARKDOWN',
      status: status(post.status, post.hidden, !!post.acceptedAnswerId, post.answersCount),
      score: post.score,
      upvotesCount: 0,
      downvotesCount: 0,
      myVote: post.myVote,
      answersCount: post.answersCount,
      viewsCount: 0,
      isFeatured: false,
      isTeacherValidated: post.validated,
      isDeleted: false,
      createdAt: post.createdAt,
      updatedAt: post.updatedAt,
      tags: post.tags.map(tag),
      attachments: [],
      comments: post.comments.map(comment),
      answers: answers.items.map(answer),
      page,
      size,
      totalAnswers: answers.totalItems,
      totalPages: Math.ceil(answers.totalItems / size),
    })),
  );
}

const FEED_TABS: Readonly<Record<string, string>> = {
  popular: 'POPULAR',
  unanswered: 'UNANSWERED',
};

function feed({ path, query }: OldRequest, monolith: Monolith): Observable<unknown> {
  return monolith
    .get<Page<Summary>>(`${API}/cohorts/${path['cohort']}/posts`, {
      tab: FEED_TABS[query.get('tab') ?? ''] ?? 'RECENT',
      forumId: query.get('forum_id'),
      tag: query.get('tag'),
      page: Number(query.get('page') ?? 0),
      size: Number(query.get('size') ?? 20),
    })
    .pipe(
      map(found => ({
        items: found.items.map(p => ({
          id: p.id,
          forumId: p.forumId,
          postType: 'QUESTION',
          title: p.title,
          status: status(p.status, p.hidden, p.accepted, p.answersCount),
          author: author(p.author),
          tags: p.tags.map(tag),
          score: p.score,
          answersCount: p.answersCount,
          isFeatured: false,
          hasAcceptedAnswer: p.accepted,
          createdAt: p.createdAt,
          excerpt: p.excerpt,
          attachments: [],
          isTeacherValidated: p.validated,
        })),
        page: found.page,
        size: found.size,
        total: found.totalItems,
      })),
    );
}

function forum(f: Forum) {
  return {
    id: f.id,
    cohortId: f.cohortId,
    title: f.title,
    description: f.description,
    displayOrder: f.displayOrder,
    isOfficial: true,
    isArchived: f.archived,
    createdByUserId: '',
    createdAt: f.createdAt,
  };
}

/** Editing sends only what changed; the old names of the body are the monolith's `body`. */
const postRequest = (body: Record<string, unknown>) => ({
  title: body['title'],
  body: body['contentMarkdown'],
  tags: body['tags'],
});

const vote = (target: 'posts' | 'answers'): AdapterRoute => ({
  method: 'PUT',
  path: `${OLD}/${target}/:id/vote`,
  handle: ({ path, body }, monolith) =>
    monolith
      .put<{ score: number; myVote: number }>(`${API}/${target}/${path['id']}/vote`, {
        value: body['value'],
      })
      .pipe(map(result => ({ ...result, upvotesCount: 0, downvotesCount: 0 }))),
});

/** Comments, their edition and the deletion of anything: same route, renamed body or none. */
const commentOn = (target: 'posts' | 'answers'): AdapterRoute => ({
  method: 'POST',
  path: `${OLD}/${target}/:id/comments`,
  handle: ({ path, body }, monolith) =>
    monolith
      .post<Comment>(`${API}/${target}/${path['id']}/comments`, { body: body['contentText'] })
      .pipe(map(comment)),
});

const remove = (target: 'posts' | 'answers' | 'comments'): AdapterRoute => ({
  method: 'DELETE',
  path: `${OLD}/${target}/:id`,
  handle: ({ path }, monolith) => monolith.send('DELETE', `${API}/${target}/${path['id']}`),
});

const REPORTED = { POST: 'posts', ANSWER: 'answers', COMMENT: 'comments' } as const;

interface Report {
  id: string;
  cohortId: string;
  postId: string;
  targetType: keyof typeof REPORTED;
  targetId: string;
  reason: string;
  description: string | null;
  status: string;
  reporter: Author | null;
  targetExcerpt: string;
  targetHidden: boolean;
  targetDeleted: boolean;
  resolutionNotes: string | null;
  resolvedBy: Author | null;
  resolvedAt: string | null;
  createdAt: string;
}

/** The monolith does not say who wrote the reported content: the tray shows it as unknown. */
function report(r: Report) {
  return {
    id: r.id,
    cohortId: r.cohortId,
    targetType: r.targetType,
    targetId: r.targetId,
    targetPostId: r.postId,
    reason: r.reason,
    description: r.description,
    status: r.status,
    createdAt: r.createdAt,
    reporterUserId: r.reporter?.id ?? '',
    reporterDisplayName: r.reporter ? author(r.reporter).displayName : null,
    reporterAvatarUrl: null,
    reviewedByUserId: r.resolvedBy?.id ?? null,
    reviewedByDisplayName: r.resolvedBy ? author(r.resolvedBy).displayName : null,
    reviewedAt: r.resolvedAt,
    resolutionNotes: r.resolutionNotes,
    lastModifiedAt: null,
    targetAuthorUserId: null,
    targetAuthorDisplayName: null,
    targetAuthorAvatarUrl: null,
    targetExcerpt: r.targetDeleted ? null : r.targetExcerpt,
    targetHidden: r.targetDeleted ? null : r.targetHidden,
  };
}

const resolveReport = (monolith: Monolith, id: string, outcome: unknown, notes: unknown) =>
  monolith.post<Report>(`${API}/reports/${id}/resolve`, { status: outcome, notes });

/**
 * The old hide from a report also resolved it; the monolith hides and resolves apart, so it takes
 * two requests. Restoring only restores: the report was already closed.
 */
const moderate = (target: 'posts' | 'answers' | 'comments'): AdapterRoute => ({
  method: 'POST',
  path: `${OLD}/${target}/:id/moderation`,
  handle: ({ path, body }, monolith) => {
    const { action, reason, reportId } = body as Record<string, string | undefined>;
    return monolith
      .post<{ hidden: boolean }>(`${API}/${target}/${path['id']}/moderation`, { action, reason })
      .pipe(
        switchMap(({ hidden }) =>
          action === 'HIDE' && reportId
            ? resolveReport(monolith, reportId, 'RESOLVED', reason).pipe(
                map(resolved => ({ hidden, reportStatus: resolved.status })),
              )
            : of({ hidden, reportStatus: null }),
        ),
      );
  },
});

export const COMMUNITY_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: `${OLD}/cohorts/:cohort`,
    handle: ({ path }, monolith) =>
      monolith.get<Community>(`${API}/cohorts/${path['cohort']}`).pipe(
        map(community => ({
          id: community.cohortId,
          cohortId: community.cohortId,
          courseBaseId: '',
          name: community.name,
          status: community.readOnly ? 'READ_ONLY' : 'ACTIVE',
          createdAt: '',
          archivedAt: null,
        })),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/cohorts/:cohort/me`,
    handle: ({ path }, monolith) =>
      forkJoin({
        community: monolith.get<Community>(`${API}/cohorts/${path['cohort']}`),
        session: monolith.get<{ account: { id: string } }>('/api/v1/auth/me'),
      }).pipe(
        map(({ community: { cohortId, readOnly, myRole, can }, session }) => ({
          userId: session.account.id,
          cohortId,
          cohortRole: ROLES[myRole],
          isCohortModerator: false,
          isReadOnly: readOnly,
          permissions: {
            canCreatePosts: can.post,
            canReply: can.post,
            canVote: can.post,
            // Of the moderation only the tray is connected: the rest is not offered.
            canEditTagsAndTitles: false,
            canCloseQuestions: false,
            canMarkDuplicates: false,
            canHideContent: false,
            canManageReports: can.moderate,
            canValidateOfficially: false,
            canLockPosts: false,
            canFeaturePosts: false,
            canAssignModerators: false,
            canViewAudit: false,
            canCreateForums: can.manageForums,
          },
        })),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/cohorts/:cohort/forums`,
    handle: ({ path }, monolith) =>
      monolith
        .get<Forum[]>(`${API}/cohorts/${path['cohort']}/forums`)
        .pipe(map(forums => forums.map(forum))),
  },
  {
    method: 'POST',
    path: `${OLD}/cohorts/:cohort/forums`,
    handle: ({ path, body }, monolith) =>
      monolith.post<Forum>(`${API}/cohorts/${path['cohort']}/forums`, body).pipe(map(forum)),
  },
  {
    method: 'PUT',
    path: `${OLD}/cohorts/:cohort/forums/order`,
    handle: ({ path, body }, monolith) =>
      monolith
        .put<Forum[]>(`${API}/cohorts/${path['cohort']}/forums/order`, body)
        .pipe(map(forums => forums.map(forum))),
  },
  {
    method: 'PATCH',
    path: `${OLD}/forums/:id`,
    handle: ({ path, body }, monolith) =>
      (body['isArchived'] === true
        ? monolith.post<Forum>(`${API}/forums/${path['id']}/archive`)
        : monolith
            .send<Forum>('PATCH', `${API}/forums/${path['id']}`, { body })
            .pipe(map(response => response.body!))
      ).pipe(map(forum)),
  },
  {
    // The monolith keeps no activity numbers: the block stays empty.
    method: 'GET',
    path: `${OLD}/cohorts/:cohort/summary`,
    handle: () =>
      new Observable(subscriber => {
        subscriber.next(null);
        subscriber.complete();
      }),
  },
  {
    method: 'GET',
    path: `${OLD}/cohorts/:cohort/tags`,
    handle: ({ path }, monolith) =>
      monolith
        .get<{ name: string; count: number }[]>(`${API}/cohorts/${path['cohort']}/tags`)
        .pipe(map(tags => tags.map(t => ({ ...tag(t.name), usageCount: t.count })))),
  },
  { method: 'GET', path: `${OLD}/cohorts/:cohort/posts`, handle: feed },
  {
    method: 'POST',
    path: `${OLD}/forums/:id/posts`,
    handle: ({ path, body }, monolith) =>
      monolith.post<Post>(`${API}/forums/${path['id']}/posts`, postRequest(body)).pipe(
        map(post => ({
          ...post,
          authorUserId: post.author.id,
          postType: 'QUESTION',
          contentMarkdown: post.body,
          tags: post.tags.map(tag),
        })),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/posts/:id`,
    handle: ({ path, query }, monolith) => thread(monolith, path['id'], query),
  },
  {
    method: 'PATCH',
    path: `${OLD}/posts/:id`,
    handle: ({ path, body }, monolith) =>
      monolith.send('PATCH', `${API}/posts/${path['id']}`, { body: postRequest(body) }),
  },
  {
    method: 'POST',
    path: `${OLD}/posts/:id/answers`,
    handle: ({ path, body }, monolith) =>
      monolith
        .post<Answer>(`${API}/posts/${path['id']}/answers`, { body: body['contentMarkdown'] })
        .pipe(map(answer)),
  },
  {
    method: 'PATCH',
    path: `${OLD}/answers/:id`,
    handle: ({ path, body }, monolith) =>
      monolith
        .send<Answer>('PATCH', `${API}/answers/${path['id']}`, {
          body: { body: body['contentMarkdown'] },
        })
        .pipe(map(response => answer(response.body!))),
  },
  {
    method: 'POST',
    path: `${OLD}/answers/:id/accept`,
    handle: ({ path, query }, monolith) => {
      const postId = postOfAnswer.get(path['id']);
      if (!postId) return throwError(() => new Error('answer not read yet'));
      return monolith
        .post(`${API}/answers/${path['id']}/accept`)
        .pipe(switchMap(() => thread(monolith, postId, query)));
    },
  },
  {
    method: 'PATCH',
    path: `${OLD}/comments/:id`,
    handle: ({ path, body }, monolith) =>
      monolith
        .send<Comment>('PATCH', `${API}/comments/${path['id']}`, {
          body: { body: body['contentText'] },
        })
        .pipe(map(response => comment(response.body!))),
  },
  {
    // The old route names the target in the body; the monolith in the address.
    method: 'POST',
    path: `${OLD}/cohorts/:cohort/reports`,
    handle: ({ body }, monolith) =>
      monolith.post(
        `${API}/${REPORTED[body['targetType'] as keyof typeof REPORTED]}/${body['targetId'] as string}/reports`,
        { reason: body['reason'], description: body['description'] },
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/cohorts/:cohort/reports`,
    handle: ({ path, query }, monolith) =>
      monolith
        .get<Page<Report>>(`${API}/cohorts/${path['cohort']}/reports`, {
          status: query.get('status'),
          page: Number(query.get('page') ?? 0),
          size: Number(query.get('size') ?? 20),
        })
        .pipe(
          map(found => ({
            items: found.items.map(report),
            page: found.page,
            size: found.size,
            total: found.totalItems,
          })),
        ),
  },
  {
    method: 'PATCH',
    path: `${OLD}/reports/:id`,
    handle: ({ path, body }, monolith) =>
      resolveReport(monolith, path['id'], body['status'], body['resolutionNotes']).pipe(
        map(report),
      ),
  },
  moderate('posts'),
  moderate('answers'),
  moderate('comments'),
  vote('posts'),
  vote('answers'),
  commentOn('posts'),
  commentOn('answers'),
  remove('posts'),
  remove('answers'),
  remove('comments'),
];
