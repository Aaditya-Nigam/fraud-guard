import React, { useState, useRef, useEffect, ChangeEvent, DragEvent } from 'react';
import {
  Mic,
  Square,
  Upload,
  FileAudio,
  Trash2,
  Sparkles,
  Loader2,
  AlertCircle,
  ShieldCheck,
  CheckCircle2,
} from 'lucide-react';
import { useAudioRecorder } from '../hooks/useAudioRecorder';

interface AudioInputProps {
  onAudioReady: (blob: Blob, fileName?: string) => void;
  onProcess: () => void;
  isProcessing: boolean;
  audioFile: File | Blob | null;
  onReset: () => void;
}

export const AudioInput: React.FC<AudioInputProps> = ({
  onAudioReady,
  onProcess,
  isProcessing,
  audioFile,
  onReset,
}) => {
  const [activeTab, setActiveTab] = useState<'record' | 'upload'>('record');
  const [dragActive, setDragActive] = useState<boolean>(false);
  const [uploadedFileName, setUploadedFileName] = useState<string | null>(null);
  const [uploadedFileSize, setUploadedFileSize] = useState<string | null>(null);
  const [uploadedFileUrl, setUploadedFileUrl] = useState<string | null>(null);
  const [uploadError, setUploadError] = useState<string | null>(null);

  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const {
    isRecording,
    recordingTime,
    audioBlob: recordedBlob,
    audioUrl: recordedUrl,
    error: recorderError,
    startRecording,
    stopRecording,
    resetRecording,
  } = useAudioRecorder();

  // Notify parent when recorded audio is ready
  useEffect(() => {
    if (recordedBlob && activeTab === 'record') {
      const timestamp = new Date().toTimeString().split(' ')[0].replace(/:/g, '-');
      onAudioReady(recordedBlob, `recording_${timestamp}.webm`);
    }
  }, [recordedBlob, activeTab, onAudioReady]);

  // Clean up uploaded object URL
  useEffect(() => {
    return () => {
      if (uploadedFileUrl) {
        URL.revokeObjectURL(uploadedFileUrl);
      }
    };
  }, [uploadedFileUrl]);

  // Format seconds into MM:SS
  const formatTime = (totalSeconds: number): string => {
    const mins = Math.floor(totalSeconds / 60);
    const secs = totalSeconds % 60;
    return `${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}`;
  };

  // Format file size
  const formatFileSize = (bytes: number): string => {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  };

  // Handle file selection from drag-and-drop or file input
  const processSelectedFile = (file: File) => {
    setUploadError(null);

    // Validate type
    const validExtensions = ['.wav', '.mp3', '.webm', '.ogg', '.m4a'];
    const hasValidExt = validExtensions.some((ext) =>
      file.name.toLowerCase().endsWith(ext)
    );
    const isAudioType = file.type.startsWith('audio/') || hasValidExt;

    if (!isAudioType) {
      setUploadError('Invalid file format. Please upload an audio file (.wav, .mp3, .webm, .ogg).');
      return;
    }

    // Validate size (max 25MB)
    const MAX_SIZE = 25 * 1024 * 1024;
    if (file.size > MAX_SIZE) {
      setUploadError('File size exceeds the 25MB limit. Please upload a shorter audio snippet.');
      return;
    }

    if (uploadedFileUrl) {
      URL.revokeObjectURL(uploadedFileUrl);
    }

    const objectUrl = URL.createObjectURL(file);
    setUploadedFileUrl(objectUrl);
    setUploadedFileName(file.name);
    setUploadedFileSize(formatFileSize(file.size));
    onAudioReady(file, file.name);
  };

  const handleFileInputChange = (e: ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      processSelectedFile(e.target.files[0]);
    }
  };

  const handleDrag = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    e.stopPropagation();
    if (e.type === 'dragenter' || e.type === 'dragover') {
      setDragActive(true);
    } else if (e.type === 'dragleave') {
      setDragActive(false);
    }
  };

  const handleDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    e.stopPropagation();
    setDragActive(false);
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      processSelectedFile(e.dataTransfer.files[0]);
    }
  };

  const handleClearAudio = () => {
    resetRecording();
    if (uploadedFileUrl) {
      URL.revokeObjectURL(uploadedFileUrl);
    }
    setUploadedFileUrl(null);
    setUploadedFileName(null);
    setUploadedFileSize(null);
    setUploadError(null);
    if (fileInputRef.current) {
      fileInputRef.current.value = '';
    }
    onReset();
  };

  const hasAudio = Boolean(audioFile);
  const activeError = recorderError || uploadError;
  const currentAudioUrl = activeTab === 'record' ? recordedUrl : uploadedFileUrl;

  return (
    <div className="card space-y-5">
      {/* Header and Mode Switcher */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-gray-100 pb-4">
        <div>
          <h2 className="text-lg font-semibold text-slate-800">Voice Input</h2>
          <p className="text-xs text-slate-500">
            Record spoken Haryanvi speech or upload an existing audio recording
          </p>
        </div>

        {/* Tab Switcher */}
        <div
          role="tablist"
          className="inline-flex bg-gray-100 p-1 rounded-lg self-start sm:self-auto border border-gray-200"
        >
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'record'}
            disabled={isRecording || isProcessing}
            onClick={() => {
              handleClearAudio();
              setActiveTab('record');
            }}
            className={`flex items-center gap-2 px-3 py-1.5 rounded-md text-xs font-medium transition-all ${
              activeTab === 'record'
                ? 'bg-white text-indigo-700 shadow-xs font-semibold'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Mic className="w-3.5 h-3.5" />
            Live Record
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === 'upload'}
            disabled={isRecording || isProcessing}
            onClick={() => {
              handleClearAudio();
              setActiveTab('upload');
            }}
            className={`flex items-center gap-2 px-3 py-1.5 rounded-md text-xs font-medium transition-all ${
              activeTab === 'upload'
                ? 'bg-white text-indigo-700 shadow-xs font-semibold'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Upload className="w-3.5 h-3.5" />
            Upload Audio
          </button>
        </div>
      </div>

      {/* Error alert */}
      {activeError && (
        <div className="p-3.5 bg-rose-50 border border-rose-200 rounded-lg flex items-start gap-3 text-rose-800 text-xs sm:text-sm animate-in fade-in duration-200">
          <AlertCircle className="w-5 h-5 text-rose-600 shrink-0 mt-0.5" />
          <div className="flex-1">
            <span className="font-semibold block text-rose-900">Audio Error</span>
            <span>{activeError}</span>
          </div>
        </div>
      )}

      {/* TAB CONTENT: RECORD MODE */}
      {activeTab === 'record' && (
        <div className="flex flex-col items-center justify-center py-6 px-4 bg-gray-50/60 rounded-xl border border-dashed border-gray-200 text-center">
          {!isRecording && !recordedUrl && (
            <div className="flex flex-col items-center space-y-3">
              <button
                type="button"
                onClick={startRecording}
                disabled={isProcessing}
                aria-label="Start recording microphone"
                className="w-20 h-20 rounded-full bg-indigo-600 text-white flex items-center justify-center shadow-md hover:bg-indigo-500 hover:scale-105 active:scale-95 transition-all duration-200 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-indigo-300 disabled:opacity-50"
              >
                <Mic className="w-8 h-8" />
              </button>
              <div className="space-y-1">
                <span className="text-sm font-medium text-slate-700 block">
                  Click to start recording
                </span>
                <span className="text-xs text-slate-400">
                  Speak clearly in Haryanvi or Hindi dialect
                </span>
              </div>
            </div>
          )}

          {isRecording && (
            <div className="flex flex-col items-center space-y-4">
              <div className="relative">
                <div className="w-20 h-20 rounded-full bg-rose-600 text-white flex items-center justify-center shadow-lg animate-pulse ring-8 ring-rose-100">
                  <Mic className="w-8 h-8" />
                </div>
              </div>

              <div className="space-y-2">
                <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-rose-100 text-rose-700 text-sm font-mono font-semibold">
                  <span className="w-2 h-2 rounded-full bg-rose-600 animate-ping" />
                  {formatTime(recordingTime)}
                </div>
                <p className="text-xs text-slate-500">Recording speech in progress...</p>
              </div>

              <button
                type="button"
                onClick={stopRecording}
                className="inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-sm font-medium shadow-sm transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-rose-500"
              >
                <Square className="w-4 h-4 fill-white" />
                Stop Recording
              </button>
            </div>
          )}

          {!isRecording && recordedUrl && (
            <div className="w-full max-w-md space-y-3">
              <div className="flex items-center justify-between text-xs text-slate-600 px-1">
                <span className="inline-flex items-center gap-1.5 font-medium text-emerald-700 bg-emerald-50 px-2.5 py-0.5 rounded-full border border-emerald-200">
                  <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600" />
                  Recorded ({formatTime(recordingTime)})
                </span>
                <button
                  type="button"
                  onClick={handleClearAudio}
                  disabled={isProcessing}
                  className="text-slate-400 hover:text-rose-600 text-xs flex items-center gap-1 transition-colors"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                  Discard
                </button>
              </div>

              <audio
                controls
                src={recordedUrl}
                className="w-full h-11 rounded-lg focus:outline-none"
              />
            </div>
          )}
        </div>
      )}

      {/* TAB CONTENT: UPLOAD MODE */}
      {activeTab === 'upload' && (
        <div>
          {!uploadedFileName ? (
            <div
              onDragEnter={handleDrag}
              onDragLeave={handleDrag}
              onDragOver={handleDrag}
              onDrop={handleDrop}
              onClick={() => fileInputRef.current?.click()}
              className={`flex flex-col items-center justify-center p-8 rounded-xl border-2 border-dashed cursor-pointer transition-all ${
                dragActive
                  ? 'border-indigo-500 bg-indigo-50/70'
                  : 'border-gray-200 bg-gray-50/60 hover:bg-gray-50 hover:border-gray-300'
              }`}
            >
              <input
                ref={fileInputRef}
                type="file"
                accept=".wav,.mp3,.webm,.ogg,.m4a,audio/*"
                onChange={handleFileInputChange}
                className="hidden"
              />
              <div className="p-3 bg-white rounded-full shadow-xs border border-gray-100 text-indigo-600 mb-3">
                <Upload className="w-6 h-6" />
              </div>
              <p className="text-sm font-medium text-slate-700">
                <span className="text-indigo-600 font-semibold underline decoration-indigo-300">
                  Click to browse
                </span>{' '}
                or drag and drop audio
              </p>
              <p className="text-xs text-slate-400 mt-1">
                WAV, MP3, WEBM, or OGG (max 25 MB)
              </p>
            </div>
          ) : (
            <div className="p-4 bg-gray-50 rounded-xl border border-gray-200 space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-3 overflow-hidden">
                  <div className="p-2 bg-indigo-100 text-indigo-700 rounded-lg">
                    <FileAudio className="w-5 h-5 shrink-0" />
                  </div>
                  <div className="truncate">
                    <p className="text-sm font-medium text-slate-800 truncate">
                      {uploadedFileName}
                    </p>
                    <p className="text-xs text-slate-500">{uploadedFileSize}</p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={handleClearAudio}
                  disabled={isProcessing}
                  title="Remove file"
                  className="p-1.5 text-slate-400 hover:text-rose-600 hover:bg-rose-50 rounded-lg transition-colors"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>

              {currentAudioUrl && (
                <audio
                  controls
                  src={currentAudioUrl}
                  className="w-full h-10 rounded-lg focus:outline-none"
                />
              )}
            </div>
          )}
        </div>
      )}

      {/* Action footer */}
      <div className="pt-2 flex flex-col sm:flex-row items-center justify-between gap-4">
        <p className="text-2xs sm:text-xs text-slate-400 flex items-center gap-1.5">
          <ShieldCheck className="w-3.5 h-3.5 text-slate-400 shrink-0" />
          Audio will be processed by external AI services.
        </p>

        <button
          type="button"
          onClick={onProcess}
          disabled={!hasAudio || isRecording || isProcessing}
          className="btn-primary w-full sm:w-auto inline-flex items-center justify-center gap-2 shadow-sm"
        >
          {isProcessing ? (
            <>
              <Loader2 className="w-4 h-4 animate-spin" />
              <span>Processing Audio...</span>
            </>
          ) : (
            <>
              <Sparkles className="w-4 h-4" />
              <span>Analyze Audio</span>
            </>
          )}
        </button>
      </div>
    </div>
  );
};
