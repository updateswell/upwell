import { decide, explain } from '../decide';
import type { DecisionInput } from '../types';
import { APK, androidInstalled, apk, input, play, policy } from './fixtures';

/** A sideloaded install (build 330) whose policy ships the APK of latest (340). */
function sideloaded(over: Partial<DecisionInput> = {}): DecisionInput {
  return input({
    installed: androidInstalled({ installSource: 'sideload' }),
    policy: policy({ android: { apk: APK } }),
    store: apk(),
    ...over,
  });
}

describe('APK updates (sideloaded Android)', () => {
  it('recommends installing the APK of latest', () => {
    expect(decide(sideloaded())).toMatchObject({
      kind: 'store.recommended',
      reason: 'newerVersion',
      flow: 'apkInstall',
      target: { version: '3.4.0', build: '340' },
    });
  });

  it('requires it below minimum', () => {
    const d = decide(
      sideloaded({ installed: androidInstalled({ installSource: 'sideload', buildNumber: '290' }) })
    );
    expect(d).toMatchObject({ kind: 'store.required', reason: 'belowMinimum', flow: 'apkInstall' });
  });

  it('falls back to the store link when the app cannot install APKs', () => {
    const { decision, trace } = explain(sideloaded({ store: null }));
    expect(decision).toMatchObject({ kind: 'store.recommended', flow: 'storeLink' });
    expect(trace).toContain(
      'flow: policy has an APK, but this build cannot install it (add REQUEST_INSTALL_PACKAGES); using store link'
    );
  });

  it('keeps dev builds on the store link', () => {
    const d = decide(sideloaded({ installed: androidInstalled({ installSource: 'unknown' }) }));
    expect(d).toMatchObject({ kind: 'store.recommended', flow: 'storeLink' });
  });

  it('keeps Play installs on Play', () => {
    const d = decide(sideloaded({ installed: androidInstalled(), store: play() }));
    expect(d).toMatchObject({ kind: 'store.recommended', flow: 'playFlexible' });
  });

  it('shows download progress', () => {
    const d = decide(
      sideloaded({
        store: apk({
          build: '340',
          installStatus: 'downloading',
          bytesDownloaded: 25,
          totalBytesToDownload: 100,
        }),
      })
    );
    expect(d).toMatchObject({
      kind: 'store.downloading',
      progress: 0.25,
      required: false,
      target: { version: '3.4.0', build: '340' },
    });
  });

  it('marks a required download as required', () => {
    const d = decide(
      sideloaded({
        installed: androidInstalled({ installSource: 'sideload', buildNumber: '290' }),
        store: apk({ build: '340', installStatus: 'downloading' }),
      })
    );
    expect(d).toMatchObject({ kind: 'store.downloading', required: true, progress: null });
  });

  it('is ready to install once the APK is downloaded', () => {
    const d = decide(sideloaded({ store: apk({ build: '340', installStatus: 'downloaded' }) }));
    expect(d).toMatchObject({ kind: 'store.readyToInstall', target: { build: '340' } });
  });

  it('keeps a downloaded required update on the blocking screen', () => {
    const { decision, trace } = explain(
      sideloaded({
        installed: androidInstalled({ installSource: 'sideload', buildNumber: '290' }),
        store: apk({ build: '340', installStatus: 'downloaded' }),
      })
    );
    expect(decision).toMatchObject({ kind: 'store.required', flow: 'apkInstall' });
    expect(trace).toContain(
      'apk: build 340 downloaded; required, so it installs from the blocking screen'
    );
  });

  it('ignores a downloaded APK older than latest', () => {
    const { decision, trace } = explain(
      sideloaded({ store: apk({ build: '335', installStatus: 'downloaded' }) })
    );
    expect(decision).toMatchObject({ kind: 'store.recommended', flow: 'apkInstall' });
    expect(trace).toContain('apk: downloaded build 335 is not latest 340; ignoring it');
  });

  it('ignores a downloaded APK the install already has', () => {
    const d = decide(
      sideloaded({
        installed: androidInstalled({ installSource: 'sideload', buildNumber: '340' }),
        store: apk({ build: '340', installStatus: 'downloaded' }),
      })
    );
    expect(d.kind).toBe('upToDate');
  });

  it('offers the update again after a failed download, explaining why', () => {
    const { decision, trace } = explain(
      sideloaded({
        store: apk({ build: '340', installStatus: 'failed', error: 'checksum mismatch' }),
      })
    );
    expect(decision).toMatchObject({ kind: 'store.recommended', flow: 'apkInstall' });
    expect(trace).toContain('apk: last attempt failed (checksum mismatch)');
  });
});
