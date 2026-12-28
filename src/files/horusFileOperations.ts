import {NativeModules} from 'react-native';

export type HorusFileRoot = 'home' | 'workspace';
export type HorusFileOperation =
  | 'create_file'
  | 'create_directory'
  | 'rename'
  | 'copy'
  | 'move'
  | 'delete';

export type HorusFileOperationRequest = Readonly<{
  operation: HorusFileOperation;
  root: HorusFileRoot;
  path: readonly string[];
  destinationRoot?: HorusFileRoot;
  destinationPath?: readonly string[];
  newName?: string;
}>;

type NativeResponse =
  | Readonly<{status: 'success'}>
  | Readonly<{status: 'error'; errorCode: string}>;

type NativeFileManager = {
  perform(request: HorusFileOperationRequest): Promise<NativeResponse>;
};

const nativeManager = NativeModules.HorusFileManager as NativeFileManager | undefined;

/** Performs a bounded, symlink-safe operation inside HORUS's guest files. */
export async function performHorusFileOperation(
  request: HorusFileOperationRequest,
): Promise<void> {
  if (!nativeManager?.perform) {
    throw new Error('El gestor nativo de archivos de HORUS no está disponible.');
  }
  const response = await nativeManager.perform(request);
  if (response.status !== 'success') {
    throw new Error(`No se pudo completar la operación: ${response.errorCode}`);
  }
}
