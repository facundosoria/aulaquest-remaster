import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { describe, expect, it, vi } from 'vitest';

import { provideSpanishI18n } from '../../../core/i18n/i18n-testing';
import { MonolithChallengesApi, PathSection } from './monolith-challenges.api';
import { PathEditorPageComponent } from './path-editor-page.component';
import { StudentPathPageComponent } from './student-path-page.component';

const section: PathSection = {
  id: 's1',
  name: 'Unidad 1',
  position: 0,
  nodes: [
    {
      id: 'n1',
      type: 'CONTENT',
      title: 'Lectura',
      challengeId: null,
      position: 0,
      state: 'AVAILABLE',
      description: 'El capítulo dos',
      resourceUrl: 'https://example.org/apunte',
    },
  ],
};

describe('content nodes of the path', () => {
  const setup = (api: Partial<Record<keyof MonolithChallengesApi, unknown>>) =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideSpanishI18n(),
        { provide: MonolithChallengesApi, useValue: api },
      ],
    });

  it('shows the student what to read and its link', () => {
    setup({ myPath: () => of({ sections: [section], xp: { total: 0 }, level: { level: 1 } }) });
    const fixture = TestBed.createComponent(StudentPathPageComponent);
    fixture.componentRef.setInput('id', 'c1');
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.textContent).toContain('El capítulo dos');
    expect(page.textContent).toContain('Para leer');
    expect(page.querySelector('a[href="https://example.org/apunte"]')).not.toBeNull();
  });

  it('saves what to read and asks for no rule after a reading', () => {
    const createNode = vi.fn(() => of({}));
    setup({ createNode, path: () => of({ sections: [] }), challenges: () => of([]) });
    const fixture = TestBed.createComponent(PathEditorPageComponent);
    fixture.componentRef.setInput('id', 'c1');
    const editor = fixture.componentInstance;

    editor.startNode(section);
    editor.kind.set('CONTENT');
    editor.title.set('Otra lectura');
    editor.resourceUrl.set(' https://example.org/b ');
    editor.addNode(section);

    expect(createNode).toHaveBeenCalledWith('s1', {
      type: 'CONTENT',
      title: 'Otra lectura',
      challengeId: undefined,
      description: undefined,
      resourceUrl: 'https://example.org/b',
      position: 1,
      rule: undefined,
    });
  });
});
