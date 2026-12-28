import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom, lastValueFrom, toArray } from 'rxjs';
import { EventStream, EventStreamParser } from './api/event-stream';
import { Problem } from './http/problem';
import { enUS } from './i18n/en-US';
import { I18n } from './i18n/i18n';
import { ptBR } from './i18n/pt-BR';

describe('EventStreamParser', () => {
  it('accepts chunks that end anywhere', () => {
    const text =
      'event:token\ndata:{"text":"a\\nb"}\n\n: comment\n\nevent: completed\r\ndata: {"n":1}\r\n\r\n';
    for (const size of [1, 3, 7, 1000]) {
      const parser = new EventStreamParser();
      const events = [];
      for (let i = 0; i < text.length; i += size) {
        events.push(...parser.push(text.slice(i, i + size)));
      }
      expect(events).toEqual([
        { name: 'token', data: { text: 'a\nb' } },
        { name: 'completed', data: { n: 1 } },
      ]);
    }
  });
});

describe('EventStream', () => {
  afterEach(() => vi.unstubAllGlobals());
  const respond = (body: string, status = 200) =>
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response(body, { status })),
    );

  it('emits the events and completes', async () => {
    respond('event:frame\ndata:1\n\nevent:frame\ndata:2\n\n');
    const events = await lastValueFrom(TestBed.inject(EventStream).post('/x', {}).pipe(toArray()));
    expect(events.map((e) => e.data)).toEqual([1, 2]);
  });
  it('turns an error event into a problem', async () => {
    respond('event:error\ndata:{"code":"ai-timeout","detail":"slow"}\n\n');
    await expect(firstValueFrom(TestBed.inject(EventStream).post('/x', {}))).rejects.toMatchObject({
      code: 'ai-timeout',
    });
  });
  it('turns a refused request into a problem', async () => {
    respond('{"code":"too-many-tasks","detail":"busy"}', 429);
    await expect(firstValueFrom(TestBed.inject(EventStream).post('/x', {}))).rejects.toMatchObject({
      code: 'too-many-tasks',
      status: 429,
    });
  });
  it('closes the connection when nobody is listening', async () => {
    let signal: AbortSignal | undefined;
    vi.stubGlobal(
      'fetch',
      vi.fn((_: string, init: RequestInit) => {
        signal = init.signal!;
        return new Promise(() => undefined);
      }),
    );
    TestBed.inject(EventStream).post('/x', {}).subscribe().unsubscribe();
    expect(signal!.aborted).toBe(true);
  });
});

describe('Problem', () => {
  it('reads problem details', () => {
    const p = Problem.from(
      new HttpErrorResponse({
        status: 422,
        error: { code: 'invalid-name', detail: 'x', errors: [{ field: 'name', message: 'blank' }] },
      }),
    );
    expect(p).toMatchObject({
      status: 422,
      code: 'invalid-name',
      fields: [{ field: 'name', message: 'blank' }],
    });
  });
  it('recognises network failures and answers that are not JSON', () => {
    expect(Problem.from(new HttpErrorResponse({ status: 0 })).code).toBe('offline');
    expect(Problem.fromBody(502, '<html>').code).toBe('internal-error');
  });
});

describe('I18n', () => {
  it('has the same parameters in both languages', () => {
    const parameters = (text: string) => (text.match(/\{\w+}/g) ?? []).sort();
    for (const key of Object.keys(enUS) as (keyof typeof enUS)[]) {
      expect(parameters(ptBR[key]), key).toEqual(parameters(enUS[key]));
    }
  });
  it('changes the language, numbers and currency without reloading', async () => {
    const i18n = TestBed.inject(I18n);
    await i18n.use('pt-BR');
    expect(i18n.t('project.version', { n: 3 })).toBe('Versão 3');
    expect(i18n.number(1234.5, 1)).toBe('1.234,5');
    expect(i18n.money(10, 'BRL').replace(/\s/, ' ')).toBe('R$ 10,00');
    await i18n.use('en-US');
    expect(i18n.t('project.version', { n: 3 })).toBe('Version 3');
    expect(i18n.number(1234.5, 1)).toBe('1,234.5');
    expect(document.documentElement.lang).toBe('en-US');
  });
  it('shows unknown values without inventing them', () => {
    const i18n = TestBed.inject(I18n);
    expect(i18n.number(null)).toBe('—');
    expect(i18n.money(1, 'XXX')).toBe('1');
    expect(i18n.label('SOMETHING_NEW')).toBe('something new');
  });
});
