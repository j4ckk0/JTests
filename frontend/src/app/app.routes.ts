import { Routes } from '@angular/router';
import { Chat } from './chat/chat';
import { ModelView } from './model/model-view';
import { RunDetail } from './runs/run-detail';
import { Runs } from './runs/runs';
import { Sites } from './sites/sites';
import { Suites } from './suites/suites';
import { TestDetail } from './tests/test-detail';
import { Tests } from './tests/tests';

/** The page's places; their parameters reach the components as inputs (withComponentInputBinding). */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'chat' },
  { path: 'chat', component: Chat, title: 'Chat · JTests' },
  { path: 'tests', component: Tests, title: 'Tests · JTests' },
  { path: 'tests/:name', component: TestDetail, title: 'Test · JTests' },
  { path: 'suites', component: Suites, title: 'Suites · JTests' },
  { path: 'runs', component: Runs, title: 'Runs · JTests' },
  { path: 'runs/:id', component: RunDetail, title: 'Run · JTests' },
  { path: 'sites', component: Sites, title: 'Sites · JTests' },
  { path: 'model', component: ModelView, title: 'Language model · JTests' },
  { path: '**', redirectTo: 'chat' },
];
