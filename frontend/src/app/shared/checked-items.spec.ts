import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { CheckedItems } from './checked-items';
import { ViewCall } from './view-call';

describe('CheckedItems', () => {
  it('acts only on the rows checked and shown, in the list’s order', () => {
    const shown = signal<readonly string[]>(['A', 'B', 'C']);
    const items = new CheckedItems(shown);
    items.check('C', true);
    items.check('A', true);
    expect(items.keys()).toEqual(['A', 'C']);
    shown.set(['B', 'C']);
    expect(items.keys(), 'A hidden by the filter: not acted on').toEqual(['C']);
    items.checkAll(true);
    expect(items.allChecked()).toBe(true);
    shown.set(['A', 'B', 'C']);
    expect(items.keys(), 'A checked before, shown again').toEqual(['A', 'B', 'C']);
    items.checkAll(false);
    expect(items.count()).toBe(0);
  });

  it('deletes one after the other and stops at the first refusal, saying which were deleted', () => {
    TestBed.configureTestingModule({});
    const call = TestBed.runInInjectionContext(() => new ViewCall());
    const items = new CheckedItems(signal(['A', 'B', 'C']));
    items.checkAll(true);
    const asked: string[] = [];
    let deleted: string[] = [];
    items.deleteChecked(call, (key) => {
      asked.push(key);
      return key === 'B' ? throwError(() => new Error('refused')) : of({});
    }, (gone) => (deleted = gone));
    expect(asked).toEqual(['A', 'B']);
    expect(deleted).toEqual(['A']);
    expect(items.keys(), 'the refused one and those after it stay checked').toEqual(['B', 'C']);
    expect(call.busy()).toBeUndefined();
    expect(call.error()).toBeDefined();
  });
});
