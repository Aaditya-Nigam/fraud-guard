import React, { useState } from 'react';
import {
  Clock,
  Trash2,
  ChevronDown,
  ChevronUp,
  FileAudio,
  ArrowRight,
  ShieldAlert,
} from 'lucide-react';
import { HistoryEntry, RiskLevel, AssessmentCategory } from '../types';

interface HistoryPanelProps {
  history: HistoryEntry[];
  onClearHistory: () => void;
  onSelectEntry: (entry: HistoryEntry) => void;
}

export const HistoryPanel: React.FC<HistoryPanelProps> = ({
  history,
  onClearHistory,
  onSelectEntry,
}) => {
  const [isExpanded, setIsExpanded] = useState<boolean>(true);

  const getRiskBadgeClass = (risk?: RiskLevel) => {
    switch (risk) {
      case RiskLevel.HIGH:
        return 'bg-rose-100 text-rose-800 border-rose-300';
      case RiskLevel.MEDIUM:
        return 'bg-amber-100 text-amber-800 border-amber-300';
      case RiskLevel.LOW:
        return 'bg-emerald-100 text-emerald-800 border-emerald-300';
      default:
        return 'bg-slate-100 text-slate-700 border-slate-300';
    }
  };

  const getAssessmentLabel = (category?: AssessmentCategory) => {
    switch (category) {
      case AssessmentCategory.POTENTIAL_FRAUD_INDICATORS:
        return 'Suspicious';
      case AssessmentCategory.NO_CLEAR_INDICATORS:
        return 'Clear';
      case AssessmentCategory.INCONCLUSIVE:
        return 'Inconclusive';
      default:
        return 'Pending';
    }
  };

  return (
    <div className="card space-y-4">
      {/* Header bar */}
      <div className="flex items-center justify-between border-b border-gray-100 pb-3">
        <button
          type="button"
          onClick={() => setIsExpanded(!isExpanded)}
          className="flex items-center gap-2 text-left group focus-visible:outline-none"
        >
          <div className="p-1.5 bg-indigo-50 text-indigo-600 rounded-lg group-hover:bg-indigo-100 transition-colors">
            <Clock className="w-4 h-4" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h3 className="text-base font-semibold text-slate-800">Session History</h3>
              <span className="badge bg-slate-100 text-slate-600 border border-slate-200">
                {history.length}
              </span>
            </div>
            <p className="text-2xs text-slate-400">In-memory history of current session</p>
          </div>
          {isExpanded ? (
            <ChevronUp className="w-4 h-4 text-slate-400 ml-2" />
          ) : (
            <ChevronDown className="w-4 h-4 text-slate-400 ml-2" />
          )}
        </button>

        {history.length > 0 && isExpanded && (
          <button
            type="button"
            onClick={onClearHistory}
            className="inline-flex items-center gap-1.5 text-xs text-slate-500 hover:text-rose-600 px-2.5 py-1.5 rounded-md hover:bg-rose-50 transition-colors"
            title="Clear all session history"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span>Clear All</span>
          </button>
        )}
      </div>

      {/* Content */}
      {isExpanded && (
        <div>
          {history.length === 0 ? (
            <div className="py-8 text-center bg-gray-50/60 rounded-xl border border-dashed border-gray-200">
              <Clock className="w-8 h-8 text-slate-300 mx-auto mb-2" />
              <p className="text-sm font-medium text-slate-600">No analyses yet</p>
              <p className="text-xs text-slate-400 mt-0.5">
                Processed audio recordings and transcript assessments will appear here.
              </p>
            </div>
          ) : (
            <div className="space-y-2.5 max-h-96 overflow-y-auto pr-1">
              {history.map((entry) => {
                const summary =
                  entry.analysis?.summary || entry.translation.translated_text || '';
                const truncatedSummary =
                  summary.length > 100 ? `${summary.slice(0, 100)}...` : summary;

                const formattedTime = new Date(entry.timestamp).toLocaleTimeString([], {
                  hour: '2-digit',
                  minute: '2-digit',
                });

                return (
                  <div
                    key={entry.id}
                    onClick={() => onSelectEntry(entry)}
                    role="button"
                    tabIndex={0}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        onSelectEntry(entry);
                      }
                    }}
                    className="p-3 bg-white hover:bg-indigo-50/30 rounded-xl border border-gray-200 hover:border-indigo-300 transition-all cursor-pointer group space-y-2 shadow-2xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
                  >
                    <div className="flex items-center justify-between text-xs gap-2">
                      <div className="flex items-center gap-1.5 text-slate-500 font-medium truncate">
                        <FileAudio className="w-3.5 h-3.5 text-slate-400 shrink-0" />
                        <span className="truncate">
                          {entry.audioFileName || 'Direct Transcript'}
                        </span>
                        <span className="text-slate-300">•</span>
                        <span className="text-2xs text-slate-400 shrink-0">{formattedTime}</span>
                      </div>

                      <div className="flex items-center gap-1.5 shrink-0">
                        {entry.analysis ? (
                          <>
                            <span
                              className={`badge border text-2xs ${getRiskBadgeClass(
                                entry.analysis.risk_level
                              )}`}
                            >
                              {entry.analysis.risk_level}
                            </span>
                            <span className="badge bg-slate-100 text-slate-700 text-2xs">
                              {getAssessmentLabel(entry.analysis.assessment)}
                            </span>
                          </>
                        ) : (
                          <span className="badge bg-slate-100 text-slate-500 text-2xs">
                            Translation Only
                          </span>
                        )}
                      </div>
                    </div>

                    <p className="text-xs text-slate-600 line-clamp-2 leading-relaxed">
                      {truncatedSummary}
                    </p>

                    <div className="flex items-center justify-end text-2xs font-medium text-indigo-600 group-hover:translate-x-0.5 transition-transform">
                      <span className="inline-flex items-center gap-1">
                        View Details <ArrowRight className="w-3 h-3" />
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
