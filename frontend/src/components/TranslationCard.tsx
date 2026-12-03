import React, { useState, useEffect } from 'react';
import {
  FileText,
  Copy,
  Check,
  Edit3,
  RotateCcw,
  RefreshCw,
  ChevronDown,
  ChevronUp,
  Sparkles,
  Info,
  Languages,
} from 'lucide-react';
import { TranslationResponse } from '../types';

interface TranslationCardProps {
  translation: TranslationResponse;
  onReanalyze: (text: string, isEdited: boolean) => void;
  isAnalyzing: boolean;
}

export const TranslationCard: React.FC<TranslationCardProps> = ({
  translation,
  onReanalyze,
  isAnalyzing,
}) => {
  const [isEditing, setIsEditing] = useState<boolean>(false);
  const [currentText, setCurrentText] = useState<string>(translation.translated_text);
  const [draftText, setDraftText] = useState<string>(translation.translated_text);
  const [isEditedFromOriginal, setIsEditedFromOriginal] = useState<boolean>(false);
  const [copied, setCopied] = useState<boolean>(false);
  const [showSource, setShowSource] = useState<boolean>(false);

  // Sync state if new translation prop arrives
  useEffect(() => {
    setCurrentText(translation.translated_text);
    setDraftText(translation.translated_text);
    setIsEditing(false);
    setIsEditedFromOriginal(false);
  }, [translation.translated_text]);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(currentText);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // Fallback
    }
  };

  const handleStartEdit = () => {
    setDraftText(currentText);
    setIsEditing(true);
  };

  const handleSaveEdit = () => {
    const trimmed = draftText.trim();
    if (trimmed.length > 0) {
      setCurrentText(trimmed);
      const changed = trimmed !== translation.translated_text;
      setIsEditedFromOriginal(changed);
      setIsEditing(false);
    }
  };

  const handleCancelEdit = () => {
    setDraftText(currentText);
    setIsEditing(false);
  };

  const handleReanalyzeClick = () => {
    onReanalyze(currentText, isEditedFromOriginal);
  };

  const confidencePercentage =
    translation.confidence !== null && translation.confidence !== undefined
      ? Math.round(translation.confidence * 100)
      : null;

  return (
    <div className="card space-y-4">
      {/* Header bar */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2 border-b border-gray-100 pb-3">
        <div className="flex items-center gap-2 flex-wrap">
          <div className="p-1.5 bg-indigo-50 text-indigo-600 rounded-lg">
            <FileText className="w-4 h-4" />
          </div>
          <h3 className="text-base font-semibold text-slate-800">English Translation</h3>

          {/* Badges */}
          {translation.is_demo && (
            <span className="badge bg-amber-50 text-amber-700 border border-amber-200">
              Demo Output
            </span>
          )}

          {confidencePercentage !== null && (
            <span
              className={`badge ${
                confidencePercentage >= 80
                  ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                  : 'bg-blue-50 text-blue-700 border border-blue-200'
              }`}
              title="ASR Transcription & Translation Confidence Score"
            >
              {confidencePercentage}% confidence
            </span>
          )}

          {isEditedFromOriginal && (
            <span className="badge bg-purple-50 text-purple-700 border border-purple-200">
              User Corrected
            </span>
          )}
        </div>

        {/* Action Controls */}
        <div className="flex items-center gap-1.5 self-end sm:self-auto">
          {!isEditing && (
            <>
              <button
                type="button"
                onClick={handleCopy}
                title="Copy translation to clipboard"
                className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium text-slate-600 hover:text-slate-900 bg-gray-50 hover:bg-gray-100 rounded-md transition-colors border border-gray-200"
              >
                {copied ? (
                  <>
                    <Check className="w-3.5 h-3.5 text-emerald-600" />
                    <span className="text-emerald-700">Copied</span>
                  </>
                ) : (
                  <>
                    <Copy className="w-3.5 h-3.5 text-slate-500" />
                    <span>Copy</span>
                  </>
                )}
              </button>

              <button
                type="button"
                onClick={handleStartEdit}
                disabled={isAnalyzing}
                title="Edit transcript text"
                className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium text-slate-600 hover:text-indigo-600 bg-gray-50 hover:bg-indigo-50 rounded-md transition-colors border border-gray-200"
              >
                <Edit3 className="w-3.5 h-3.5" />
                <span>Edit</span>
              </button>
            </>
          )}
        </div>
      </div>

      {/* Main Translation Content */}
      {isEditing ? (
        <div className="space-y-3">
          <label htmlFor="transcript-edit" className="block text-xs font-medium text-slate-700">
            Edit Translated Text
          </label>
          <textarea
            id="transcript-edit"
            rows={5}
            value={draftText}
            onChange={(e) => setDraftText(e.target.value)}
            className="w-full p-3 text-sm text-slate-800 bg-white border border-indigo-300 rounded-lg shadow-2xs focus:ring-2 focus:ring-indigo-500 focus:border-indigo-500 focus:outline-none transition-all leading-relaxed"
            placeholder="Edit the translated text..."
          />

          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pt-1">
            <p className="text-xs text-amber-700 bg-amber-50/70 p-2 rounded-md border border-amber-200 flex items-center gap-1.5">
              <Info className="w-4 h-4 shrink-0 text-amber-600" />
              Editing will mark the analysis as based on corrected text
            </p>

            <div className="flex items-center gap-2 self-end sm:self-auto">
              <button
                type="button"
                onClick={handleCancelEdit}
                className="btn-secondary text-xs px-3 py-1.5"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleSaveEdit}
                disabled={!draftText.trim()}
                className="btn-primary text-xs px-3 py-1.5 inline-flex items-center gap-1.5"
              >
                <Check className="w-3.5 h-3.5" />
                Save Changes
              </button>
            </div>
          </div>
        </div>
      ) : (
        <div className="bg-gray-50/80 rounded-xl p-4 border border-gray-100">
          <p className="whitespace-pre-wrap leading-relaxed text-slate-800 text-sm sm:text-base font-normal">
            {currentText}
          </p>
        </div>
      )}

      {/* Re-analyze banner button if text was changed */}
      {isEditedFromOriginal && !isEditing && (
        <div className="flex flex-col sm:flex-row items-center justify-between p-3 bg-indigo-50/70 border border-indigo-200 rounded-lg gap-2">
          <p className="text-xs text-indigo-900 font-medium flex items-center gap-1.5">
            <Sparkles className="w-4 h-4 text-indigo-600 shrink-0" />
            Transcript text has been modified. Re-run analysis on the updated text?
          </p>
          <button
            type="button"
            onClick={handleReanalyzeClick}
            disabled={isAnalyzing}
            className="btn-primary text-xs px-3 py-1.5 w-full sm:w-auto inline-flex items-center justify-center gap-1.5 shadow-2xs"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${isAnalyzing ? 'animate-spin' : ''}`} />
            <span>Re-analyze</span>
          </button>
        </div>
      )}

      {/* Collapsible Source Text (Haryanvi) */}
      {translation.source_text && (
        <div className="border-t border-gray-100 pt-3">
          <button
            type="button"
            onClick={() => setShowSource(!showSource)}
            className="flex items-center justify-between w-full text-xs font-medium text-slate-600 hover:text-slate-900 py-1 transition-colors"
          >
            <span className="flex items-center gap-1.5">
              <Languages className="w-3.5 h-3.5 text-slate-400" />
              Original Dialect Transcript (Haryanvi / Hindi)
            </span>
            {showSource ? (
              <ChevronUp className="w-4 h-4 text-slate-400" />
            ) : (
              <ChevronDown className="w-4 h-4 text-slate-400" />
            )}
          </button>

          {showSource && (
            <div className="mt-2 p-3 bg-slate-50 border border-slate-200 rounded-lg text-slate-700 text-xs sm:text-sm font-sans leading-relaxed animate-in fade-in duration-150">
              {translation.source_text}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
