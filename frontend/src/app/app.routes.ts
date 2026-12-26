import { Routes } from '@angular/router';
import { Build } from './build/build';
import { DemoDetail } from './demos/demo-detail';
import { Demos } from './demos/demos';
import { DocumentDetail } from './documents/document-detail';
import { Documents } from './documents/documents';
import { ModelView } from './model/model-view';
import { RunDetail } from './runs/run-detail';
import { Runs } from './runs/runs';
import { SiteDetail } from './sites/site-detail';
import { SiteMap } from './sites/site-map';
import { SiteProposed } from './sites/site-proposed';
import { Sites } from './sites/sites';
import { SuiteDetail } from './suites/suite-detail';
import { Suites } from './suites/suites';
import { TestDetail } from './tests/test-detail';
import { Tests } from './tests/tests';

/**
 * The page's places; their parameters reach the components as inputs (withComponentInputBinding). Their titles are
 * keys of the page's texts (TextTitleStrategy).
 */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'build' },
  { path: 'build', component: Build, title: 'title.build' },
  // Build's old address, still in bookmarks
  { path: 'chat', redirectTo: 'build' },
  // the list, and beside it the test chosen: the list, its filter and the tests checked outlive the choice
  {
    path: 'tests',
    component: Tests,
    title: 'title.tests',
    children: [
      { path: '', component: TestDetail },
      { path: ':name', component: TestDetail },
    ],
  },
  // a link to /suites/document opens Documents
  { path: 'suites/document', redirectTo: 'documents' },
  // the list, and beside it the suite chosen (or "new"): the list outlives the choice
  {
    path: 'suites',
    component: Suites,
    title: 'title.suites',
    children: [
      { path: '', component: SuiteDetail },
      { path: ':name', component: SuiteDetail },
    ],
  },
  // the documents read for the site, and beside them the one chosen (or "new" to add one), its proposed tests to tick and build
  {
    path: 'documents',
    component: Documents,
    title: 'title.documents',
    children: [
      { path: '', component: DocumentDetail },
      { path: ':name', component: DocumentDetail },
    ],
  },
  // the list, and beside it the run chosen
  {
    path: 'runs',
    component: Runs,
    title: 'title.runs',
    children: [
      { path: '', component: RunDetail },
      { path: ':id', component: RunDetail },
    ],
  },
  // the demos' movies, and beside it the one chosen — its file's name and format apart: an address ending in ".gif"
  // is asked of the server as a file —, or a new demo ("new")
  {
    path: 'demos',
    component: Demos,
    title: 'title.demos',
    children: [
      { path: '', component: DemoDetail },
      { path: ':name', component: DemoDetail },
      { path: ':name/:format', component: DemoDetail },
    ],
  },
  // the list, and beside it the site chosen (or "new"), its map's page, or the tests proposed from it
  {
    path: 'sites',
    component: Sites,
    title: 'title.sites',
    children: [
      { path: '', component: SiteDetail },
      { path: ':id', component: SiteDetail },
      { path: ':id/map', component: SiteMap, title: 'title.siteMap' },
      { path: ':id/proposed', component: SiteProposed, title: 'title.proposed' },
    ],
  },
  { path: 'model', component: ModelView, title: 'title.model' },
  { path: '**', redirectTo: 'build' },
];
