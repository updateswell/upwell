import type { ApkStoreInfo, InstallSource, PlayInstallStatus, PlayStoreInfo } from '@upwell/core';
import { type EventSubscription, type NativeModule, requireOptionalNativeModule } from 'expo';

export interface NativeInstalledInfo {
  appId: string;
  nativeVersion: string;
  buildNumber: string;
  installSource: InstallSource;
  /** Android installer package name, when known. */
  installer?: string | null;
  installationId: string;
  osVersion: string | null;
  /** Device region, used as the default App Store lookup country. */
  regionCode?: string | null;
  /** expo-updates runtime version embedded at build time (AndroidManifest / Expo.plist). */
  embeddedRuntimeVersion?: string | null;
}

export type PlayStartResult = 'accepted' | 'canceled' | 'failed' | 'notStarted';

export interface PlayInstallStateEvent {
  status: PlayInstallStatus;
  bytesDownloaded: number;
  totalBytesToDownload: number;
  errorCode: number;
}

/** Configures Play's FakeAppUpdateManager (Android only). */
export interface PlaySimulationConfig {
  /** null → no update available. */
  availableVersionCode: number | null;
  updatePriority?: number;
  stalenessDays?: number | null;
  allowedUpdateType?: 'both' | 'flexible' | 'immediate';
  /** Whether the simulated user accepts the Play dialog. Default true. */
  userAccepts?: boolean;
  failDownload?: boolean;
  totalBytes?: number;
  /** Delay between simulated progress steps. Default 400 ms. */
  stepMs?: number;
}

/** `opened`: Android's "Install unknown apps" settings were opened; installing resumes on return. */
export type ApkStartResult = 'accepted' | 'opened' | 'failed';

type Events = {
  onPlayInstallState: (event: PlayInstallStateEvent) => void;
  onApkState: (event: ApkStoreInfo) => void;
};

export declare class UpwellNativeModule extends NativeModule<Events> {
  getInstalledInfo(): NativeInstalledInfo;
  storageGet(key: string): string | null;
  storageSet(key: string, value: string): void;
  storageRemove(key: string): void;
  // Android
  checkPlayUpdate?(): Promise<PlayStoreInfo>;
  startPlayUpdate?(type: 'flexible' | 'immediate'): Promise<PlayStartResult>;
  completePlayUpdate?(): Promise<void>;
  setPlaySimulation?(config: PlaySimulationConfig | null): boolean;
  /** null when the app doesn't declare REQUEST_INSTALL_PACKAGES (plugin option `apkUpdates`). */
  getApkState?(): ApkStoreInfo | null;
  startApkUpdate?(
    url: string,
    sha256: string | null,
    build: string,
    installWhenDone: boolean
  ): Promise<ApkStartResult>;
  installApk?(): Promise<ApkStartResult>;
  // iOS
  presentAppStore?(appStoreId: string): Promise<'dismissed'>;
}

let cached: UpwellNativeModule | null | undefined;

/** The native module, or null in Expo Go, on web and in tests. */
export function getUpwellNative(): UpwellNativeModule | null {
  if (cached === undefined) {
    try {
      cached = requireOptionalNativeModule<UpwellNativeModule>('Upwell');
    } catch {
      cached = null;
    }
  }
  return cached;
}

export type { EventSubscription };
