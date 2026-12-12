import type {
  InstalledInfo,
  PlatformPolicy,
  PlayInstallStatus,
  Platform as PlatformName,
  StoreFlow,
  StoreFlowResult,
  StoreInfo,
} from '@upwell/core';

export type { StoreFlowResult };

/** Synchronous key-value storage (SharedPreferences / UserDefaults). */
export interface KeyValueStorage {
  get(key: string): string | null;
  set(key: string, value: string): void;
  remove(key: string): void;
}

export type BaseInstalledInfo = Omit<InstalledInfo, 'runtimeVersion' | 'otaUpdateId'> & {
  regionCode?: string | null;
  /**
   * Runtime version the binary was built with, as resolved by prebuild (any runtimeVersion
   * policy). Used when the OTA adapter reports none, as expo-updates does in debug builds.
   */
  embeddedRuntimeVersion?: string | null;
};

/** The policy's `android.apk`, resolved for the `apkInstall` flow. */
export interface ApkTarget {
  url: string;
  sha256: string | null;
  /** versionCode of the APK (the policy's `latest.build`). */
  build: string;
  /** Install right after downloading (required updates), instead of waiting for a restart. */
  installWhenDone: boolean;
}

export interface StoreFlowContext {
  storeUrl: string | null;
  appStoreId: string | null;
  installed: BaseInstalledInfo;
  /** Set for the `apkInstall` flow. */
  apk?: ApkTarget | null;
}

/** Live install progress pushed by the platform: Play's, or a self-hosted APK's. */
export interface StoreProgress {
  installStatus: PlayInstallStatus;
  bytesDownloaded: number;
  totalBytesToDownload: number;
  /** APK updates: the APK's versionCode, the last error, and whether installs are silent. */
  build?: string | null;
  error?: string | null;
  silent?: boolean;
}

/**
 * Everything the controller needs from the device. `createNativePlatform()` talks to the Upwell
 * native module; `SimulatedPlatform` fakes it for dev tools and tests.
 */
export interface UpwellPlatform {
  readonly name: string;
  readonly os: PlatformName;
  readonly storage: KeyValueStorage;
  getInstalled(): Promise<BaseInstalledInfo>;
  getStoreInfo(
    installed: BaseInstalledInfo,
    policy: PlatformPolicy | undefined
  ): Promise<StoreInfo | null>;
  startStoreUpdate(flow: StoreFlow, ctx: StoreFlowContext): Promise<StoreFlowResult>;
  /** Installs a downloaded flexible update or APK (the app restarts). */
  completeStoreUpdate(): Promise<void>;
  onStoreProgress(listener: (progress: StoreProgress) => void): () => void;
}
