import { Routes } from '@angular/router';
import { Build } from './build/build';
import { ModelView } from './model/model-view';
import { RunDetail } from './runs/run-detail';
import { Runs } from './runs/runs';
import { SiteDetail } from './sites/site-detail';
import { SiteMap } from './sites/site-map';
import { Sites } from './sites/sites';
import { SuiteDetail } from './suites/suite-detail';
import { Suites } from './suites/suites';
import { TestDetail } from './tests/test-detail';
import { Tests } from './tests/tests';

/** The page's places; their parameters reach the components as inputs (withComponentInputBinding). */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'build' },
  { path: 'build', component: Build, title: 'Build · JTests' },
  // the address of earlier versions, bookmarked
  { path: 'chat', redirectTo: 'build' },
  // the list, and beside it the test chosen: the list, its filter and the tests checked outlive the choice
  {
    path: 'tests',
    component: Tests,
    title: 'Tests · JTests',
    children: [
      { path: '', component: TestDetail },
      { path: ':name', component: TestDetail },
    ],
  },
  // the list, and beside it the suite chosen (or "new"): the list outlives the choice
  {
    path: 'suites',
    component: Suites,
    title: 'Suites · JTests',
    children: [
      { path: '', component: SuiteDetail },
      { path: ':name', component: SuiteDetail },
    ],
  },
  // the list, and beside it the run chosen
  {
    path: 'runs',
    component: Runs,
    title: 'Runs · JTests',
    children: [
      { path: '', component: RunDetail },
      { path: ':id', component: RunDetail },
    ],
  },
  // the list, and beside it the site chosen (or "new"), or its map's page
  {
    path: 'sites',
    component: Sites,
    title: 'Sites · JTests',
    children: [
      { path: '', component: SiteDetail },
      { path: ':id', component: SiteDetail },
      { path: ':id/map', component: SiteMap, title: 'Site map · JTests' },
    ],
  },
  { path: 'model', component: ModelView, title: 'Language model · JTests' },
  { path: '**', redirectTo: 'build' },
];
