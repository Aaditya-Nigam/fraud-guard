import React, { useState, useEffect, useCallback } from 'react';
import {
  ConfigStatus,
  ProcessingStage,
  TranslationResponse,
  AnalysisResponse,
  HistoryEntry,
} from './types';
import { getConfigStatus, processAudio, analyzeTranscript } from './services/api';
import { useAnalysisHistory } from './hooks/useAnalysisHistory';
import { Header } from './components/Header';
import { AudioInput } from './components/AudioInput';
import { ProcessingSteps } from './components/ProcessingSteps';
import { TranslationCard } from './components/TranslationCard';
import { AnalysisResults } from './components/AnalysisResults';
import { HistoryPanel } from './components/HistoryPanel';
import { Footer } from './components/Footer';
import { SettingsModal } from './components/SettingsModal';
import { AlertCircle, X, RotateCcw } from 'lucide-react';

export const App: React.FC = () => {
  // Application State
  const [audioFile, setAudioFile] = useState<File | Blob | null>(null);
  const [audioFileName, setAudioFileName] = useState<string>('');
  const [stage, setStage] = useState<ProcessingStage>('idle');
  const [translation, setTranslation] = useState<TranslationResponse | null>(null);
  const [analysis, setAnalysis] = useState<AnalysisResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [configStatus, setConfigStatus] = useState<ConfigStatus | null>(null);
  const [showSettings, setShowSettings] = useState<boolean>(false);

  // History hook
  const { history, addEntry, clearHistory } = useAnalysisHistory();

  // Load backend configuration status on startup
  useEffect(() => {
    let mounted = true;
    getConfigStatus()
      .then((cfg) => {
        if (mounted) setConfigStatus(cfg);
      })
      .catch((err) => {
        console.warn('Config fetch notice:', err);
      });
    return () => {
      mounted = false;
    };
  }, []);

  // Handle new audio ready from recording or upload
  const handleAudioReady = useCallback((blob: Blob, name?: string) => {
    setAudioFile(blob);
    setAudioFileName(name || 'audio_sample.webm');
    setError(null);
    if (stage === 'error') {
      setStage('idle');
    }
  }, [stage]);

  // Reset all state to clean idle
  const handleReset = useCallback(() => {
    setAudioFile(null);
    setAudioFileName('');
    setStage('idle');
    setTranslation(null);
    setAnalysis(null);
    setError(null);
  }, []);

  // Run end-to-end processing: ASR + translation + LLM analysis
  const handleProcess = useCallback(async () => {
    if (!audioFile) return;

    setError(null);
    setStage('uploading');

    try {
      // Step 1: Uploading audio
      await new Promise((resolve) => setTimeout(resolve, 350));
      setStage('translating');

      // Call API processAudio
      const res = await processAudio(audioFile);

      if (res.error) {
        throw new Error(res.error);
      }

      if (!res.translation) {
        throw new Error('No translation returned from the speech processing pipeline.');
      }

      setTranslation(res.translation);
      setStage('translated');

      // Step 2: Content analysis
      await new Promise((resolve) => setTimeout(resolve, 300));
      setStage('analyzing');

      if (!res.analysis) {
        // If analysis was not bundled, run it explicitly
        const analysisRes = await analyzeTranscript(res.translation.translated_text, false);
        setAnalysis(analysisRes);
        addEntry({
          translation: res.translation,
          analysis: analysisRes,
          audioFileName: audioFileName || 'recording.webm',
        });
      } else {
        setAnalysis(res.analysis);
        addEntry({
          translation: res.translation,
          analysis: res.analysis,
          audioFileName: audioFileName || 'recording.webm',
        });
      }

      setStage('complete');
    } catch (err: unknown) {
      setStage('error');
      const msg = err instanceof Error ? err.message : 'An error occurred during audio processing.';
      setError(msg);
    }
  }, [audioFile, audioFileName, addEntry]);

  // Re-run analysis on modified transcript
  const handleAnalyze = useCallback(
    async (transcriptText: string, isEdited: boolean) => {
      setError(null);
      setStage('analyzing');

      try {
        const analysisRes = await analyzeTranscript(transcriptText, isEdited);
        setAnalysis(analysisRes);
        setStage('complete');

        if (translation) {
          addEntry({
            translation: {
              ...translation,
              translated_text: transcriptText,
            },
            analysis: analysisRes,
            audioFileName: audioFileName ? `${audioFileName} (edited)` : 'Transcript (edited)',
          });
        }
      } catch (err: unknown) {
        setStage('error');
        const msg = err instanceof Error ? err.message : 'Failed to analyze transcript.';
        setError(msg);
      }
    },
    [translation, audioFileName, addEntry]
  );

  // Restore entry from history into active view
  const handleSelectHistoryEntry = useCallback((entry: HistoryEntry) => {
    setTranslation(entry.translation);
    setAnalysis(entry.analysis);
    setAudioFileName(entry.audioFileName || '');
    setStage('complete');
    setError(null);

    // Smooth scroll down to analysis results
    window.scrollTo({ top: 380, behavior: 'smooth' });
  }, []);

  const isProcessing =
    stage === 'uploading' || stage === 'translating' || stage === 'analyzing';

  return (
    <div className="min-h-screen flex flex-col bg-gray-50 text-slate-700">
      {/* Header */}
      <Header
        configStatus={configStatus}
        onSettingsClick={() => setShowSettings(true)}
      />

      {/* Main container */}
      <main className="flex-1 max-w-5xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
        {/* Error notification banner */}
        {error && (
          <div className="p-4 bg-rose-50 border border-rose-200 rounded-xl flex items-start justify-between gap-3 text-rose-900 shadow-xs animate-in fade-in duration-200">
            <div className="flex items-start gap-3">
              <AlertCircle className="w-5 h-5 text-rose-600 shrink-0 mt-0.5" />
              <div>
                <h4 className="text-sm font-semibold">Processing Failed</h4>
                <p className="text-xs sm:text-sm mt-0.5 text-rose-800 leading-relaxed">{error}</p>
              </div>
            </div>
            <button
              type="button"
              onClick={() => setError(null)}
              className="text-rose-500 hover:text-rose-700 p-1 rounded-lg hover:bg-rose-100/50 transition-colors"
              aria-label="Dismiss error"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        )}

        {/* Top Grid: Audio Input & Processing Steps */}
        <div className="grid grid-cols-1 md:grid-cols-12 gap-6 items-start">
          <div className="md:col-span-7">
            <AudioInput
              onAudioReady={handleAudioReady}
              onProcess={handleProcess}
              isProcessing={isProcessing}
              audioFile={audioFile}
              onReset={handleReset}
            />
          </div>

          <div className="md:col-span-5">
            <ProcessingSteps stage={stage} />
          </div>
        </div>

        {/* Translation and Analysis Results Area */}
        {(translation || analysis) && (
          <div className="space-y-6 animate-in fade-in slide-in-from-bottom-2 duration-300">
            <div className="flex items-center justify-between border-t border-gray-200 pt-6">
              <h2 className="text-lg font-bold text-slate-800">
                Analysis & Translation Results
              </h2>
              <button
                type="button"
                onClick={handleReset}
                className="btn-secondary text-xs px-3 py-1.5 inline-flex items-center gap-1.5"
              >
                <RotateCcw className="w-3.5 h-3.5" />
                Reset Workspace
              </button>
            </div>

            {/* Translation Card */}
            {translation && (
              <TranslationCard
                translation={translation}
                onReanalyze={handleAnalyze}
                isAnalyzing={stage === 'analyzing'}
              />
            )}

            {/* Structured Analysis Results */}
            {analysis && <AnalysisResults analysis={analysis} />}
          </div>
        )}

        {/* Session History Section */}
        <div className="pt-2">
          <HistoryPanel
            history={history}
            onClearHistory={clearHistory}
            onSelectEntry={handleSelectHistoryEntry}
          />
        </div>
      </main>

      {/* Footer */}
      <Footer />

      {/* Settings Modal */}
      <SettingsModal
        configStatus={configStatus}
        isOpen={showSettings}
        onClose={() => setShowSettings(false)}
      />
    </div>
  );
};

export default App;
