import React, { useState } from 'react';
import {
  ShieldCheck,
  AlertTriangle,
  AlertCircle,
  HelpCircle,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Quote,
  FileQuestion,
  Lightbulb,
  Info,
  Calendar,
} from 'lucide-react';
import { AnalysisResponse, RiskLevel, AssessmentCategory } from '../types';

interface AnalysisResultsProps {
  analysis: AnalysisResponse;
}

export const AnalysisResults: React.FC<AnalysisResultsProps> = ({ analysis }) => {
  // Collapsible section toggles
  const [showMissing, setShowMissing] = useState<boolean>(true);
  const [showAlternative, setShowAlternative] = useState<boolean>(true);
  const [showQuestions, setShowQuestions] = useState<boolean>(true);
  const [showLimitations, setShowLimitations] = useState<boolean>(false);

  // Assessment Category styling & label
  const getAssessmentBadge = (category: AssessmentCategory) => {
    switch (category) {
      case AssessmentCategory.POTENTIAL_FRAUD_INDICATORS:
        return {
          label: 'Potential Fraud Indicators',
          icon: AlertTriangle,
          className: 'bg-amber-50 text-amber-800 border border-amber-300 font-semibold',
        };
      case AssessmentCategory.NO_CLEAR_INDICATORS:
        return {
          label: 'No Clear Fraud Indicators',
          icon: CheckCircle2,
          className: 'bg-emerald-50 text-emerald-800 border border-emerald-300 font-semibold',
        };
      case AssessmentCategory.INCONCLUSIVE:
      default:
        return {
          label: 'Inconclusive Assessment',
          icon: HelpCircle,
          className: 'bg-slate-100 text-slate-800 border border-slate-300 font-semibold',
        };
    }
  };

  // Risk Level styling
  const getRiskBadge = (level: RiskLevel) => {
    switch (level) {
      case RiskLevel.HIGH:
        return {
          label: 'HIGH RISK',
          className: 'bg-rose-600 text-white font-bold',
        };
      case RiskLevel.MEDIUM:
        return {
          label: 'MEDIUM RISK',
          className: 'bg-amber-500 text-white font-bold',
        };
      case RiskLevel.LOW:
        return {
          label: 'LOW RISK',
          className: 'bg-emerald-600 text-white font-bold',
        };
      case RiskLevel.UNKNOWN:
      default:
        return {
          label: 'UNKNOWN RISK',
          className: 'bg-slate-500 text-white font-bold',
        };
    }
  };

  // Flagged statement severity badge
  const getSeverityBadge = (severity: RiskLevel) => {
    switch (severity) {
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

  const assessmentMeta = getAssessmentBadge(analysis.assessment);
  const AssessmentIcon = assessmentMeta.icon;
  const riskMeta = getRiskBadge(analysis.risk_level);

  const formattedDate = new Date(analysis.timestamp).toLocaleTimeString([], {
    hour: '2-digit',
    minute: '2-digit',
  });

  return (
    <div className="card space-y-6">
      {/* Header bar */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 border-b border-gray-100 pb-4">
        <div className="flex items-center gap-2.5">
          <div className="p-2 bg-indigo-50 text-indigo-600 rounded-xl">
            <ShieldCheck className="w-5 h-5 text-indigo-600" />
          </div>
          <div>
            <h2 className="text-lg font-bold text-slate-800">Fraud Risk Analysis</h2>
            <p className="text-xs text-slate-500 flex items-center gap-1.5 mt-0.5">
              <Calendar className="w-3.5 h-3.5 text-slate-400" />
              Generated at {formattedDate}
            </p>
          </div>
        </div>

        {/* Global badges */}
        <div className="flex items-center gap-2 flex-wrap">
          {analysis.is_demo && (
            <span className="badge bg-amber-50 text-amber-800 border border-amber-200">
              Demo Mode
            </span>
          )}
          <span className={`badge px-3 py-1 text-xs shadow-xs ${riskMeta.className}`}>
            {riskMeta.label}
          </span>
        </div>
      </div>

      {/* Warning if prompt is placeholder */}
      {!analysis.prompt_configured && (
        <div className="p-4 bg-amber-50 border border-amber-200 rounded-xl flex items-start gap-3 text-amber-900 text-xs sm:text-sm">
          <AlertTriangle className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
          <div>
            <span className="font-semibold block text-amber-950">
              Default Prompt Active
            </span>
            <span>
              The system analysis prompt is currently set to placeholder mode. Replace the contents of{' '}
              <code className="bg-amber-100 px-1 py-0.5 rounded font-mono text-2xs">
                backend/prompts/fraud_analysis_prompt.txt
              </code>{' '}
              with your finalized prompt instructions for customized LLM evaluation.
            </span>
          </div>
        </div>
      )}

      {/* Primary Assessment Banner */}
      <div className="p-4 bg-slate-50/80 rounded-xl border border-gray-200 space-y-3">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
          <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
            Primary Assessment
          </span>
          <span
            className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs ${assessmentMeta.className}`}
          >
            <AssessmentIcon className="w-4 h-4" />
            {assessmentMeta.label}
          </span>
        </div>

        <div>
          <h3 className="text-sm font-semibold text-slate-700 mb-1">Executive Summary</h3>
          <p className="text-sm leading-relaxed text-slate-700">{analysis.summary}</p>
        </div>
      </div>

      {/* Flagged Statements Section */}
      <div className="space-y-3">
        <div className="flex items-center justify-between">
          <h3 className="text-sm font-semibold text-slate-800 flex items-center gap-2">
            <span>Flagged Statements</span>
            <span className="px-2 py-0.5 text-xs rounded-full bg-slate-100 text-slate-700 font-medium">
              {analysis.flagged_statements.length}
            </span>
          </h3>
        </div>

        {analysis.flagged_statements.length === 0 ? (
          <div className="p-4 text-center bg-gray-50 rounded-xl border border-gray-100 text-slate-500 text-xs sm:text-sm">
            <CheckCircle2 className="w-6 h-6 text-emerald-500 mx-auto mb-1.5" />
            No overtly suspicious statements or coercive requests were isolated in this transcript.
          </div>
        ) : (
          <div className="space-y-3">
            {analysis.flagged_statements.map((item, index) => (
              <div
                key={index}
                className="p-4 rounded-xl border border-gray-200 bg-white shadow-2xs hover:border-gray-300 transition-colors space-y-2.5"
              >
                <div className="flex items-start justify-between gap-3">
                  <h4 className="text-sm font-semibold text-slate-800">
                    &ldquo;{item.statement}&rdquo;
                  </h4>
                  <span
                    className={`badge border text-2xs px-2 py-0.5 shrink-0 ${getSeverityBadge(
                      item.severity
                    )}`}
                  >
                    {item.severity}
                  </span>
                </div>

                {item.evidence && (
                  <div className="flex items-start gap-2 p-2.5 bg-slate-50 rounded-lg border-l-4 border-indigo-400 text-xs text-slate-700 italic">
                    <Quote className="w-3.5 h-3.5 text-indigo-500 shrink-0 mt-0.5" />
                    <span>Evidence: &ldquo;{item.evidence}&rdquo;</span>
                  </div>
                )}

                <p className="text-xs text-slate-600 leading-relaxed">
                  <span className="font-medium text-slate-700">Rationale: </span>
                  {item.explanation}
                </p>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Suggested Follow-up Questions (Numbered List) */}
      {analysis.suggested_questions && analysis.suggested_questions.length > 0 && (
        <div className="border border-gray-200 rounded-xl overflow-hidden">
          <button
            type="button"
            onClick={() => setShowQuestions(!showQuestions)}
            className="flex items-center justify-between w-full p-4 bg-gray-50/70 text-left font-medium text-slate-800 text-sm hover:bg-gray-100/70 transition-colors"
          >
            <span className="flex items-center gap-2">
              <FileQuestion className="w-4 h-4 text-indigo-600" />
              Suggested Verification Questions ({analysis.suggested_questions.length})
            </span>
            {showQuestions ? (
              <ChevronUp className="w-4 h-4 text-slate-400" />
            ) : (
              <ChevronDown className="w-4 h-4 text-slate-400" />
            )}
          </button>

          {showQuestions && (
            <div className="p-4 bg-white border-t border-gray-200">
              <ol className="space-y-2 text-xs sm:text-sm text-slate-700 list-decimal list-inside leading-relaxed">
                {analysis.suggested_questions.map((q, i) => (
                  <li key={i} className="pl-1">
                    <span className="text-slate-800 font-normal">{q}</span>
                  </li>
                ))}
              </ol>
            </div>
          )}
        </div>
      )}

      {/* Missing Information (Bullet List) */}
      {analysis.missing_information && analysis.missing_information.length > 0 && (
        <div className="border border-gray-200 rounded-xl overflow-hidden">
          <button
            type="button"
            onClick={() => setShowMissing(!showMissing)}
            className="flex items-center justify-between w-full p-4 bg-gray-50/70 text-left font-medium text-slate-800 text-sm hover:bg-gray-100/70 transition-colors"
          >
            <span className="flex items-center gap-2">
              <HelpCircle className="w-4 h-4 text-slate-500" />
              Missing Clarifying Information ({analysis.missing_information.length})
            </span>
            {showMissing ? (
              <ChevronUp className="w-4 h-4 text-slate-400" />
            ) : (
              <ChevronDown className="w-4 h-4 text-slate-400" />
            )}
          </button>

          {showMissing && (
            <div className="p-4 bg-white border-t border-gray-200">
              <ul className="space-y-2 text-xs sm:text-sm text-slate-700 list-disc list-inside leading-relaxed">
                {analysis.missing_information.map((info, i) => (
                  <li key={i}>
                    <span>{info}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}

      {/* Alternative Explanations (Bullet List) */}
      {analysis.alternative_explanations && analysis.alternative_explanations.length > 0 && (
        <div className="border border-gray-200 rounded-xl overflow-hidden">
          <button
            type="button"
            onClick={() => setShowAlternative(!showAlternative)}
            className="flex items-center justify-between w-full p-4 bg-gray-50/70 text-left font-medium text-slate-800 text-sm hover:bg-gray-100/70 transition-colors"
          >
            <span className="flex items-center gap-2">
              <Lightbulb className="w-4 h-4 text-amber-500" />
              Benign / Alternative Explanations ({analysis.alternative_explanations.length})
            </span>
            {showAlternative ? (
              <ChevronUp className="w-4 h-4 text-slate-400" />
            ) : (
              <ChevronDown className="w-4 h-4 text-slate-400" />
            )}
          </button>

          {showAlternative && (
            <div className="p-4 bg-white border-t border-gray-200">
              <ul className="space-y-2 text-xs sm:text-sm text-slate-700 list-disc list-inside leading-relaxed">
                {analysis.alternative_explanations.map((alt, i) => (
                  <li key={i}>
                    <span>{alt}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}

      {/* Limitations (Amber Warning Styling) */}
      {analysis.limitations && analysis.limitations.length > 0 && (
        <div className="border border-amber-200 rounded-xl overflow-hidden bg-amber-50/40">
          <button
            type="button"
            onClick={() => setShowLimitations(!showLimitations)}
            className="flex items-center justify-between w-full p-4 text-left font-medium text-amber-900 text-sm hover:bg-amber-100/40 transition-colors"
          >
            <span className="flex items-center gap-2">
              <AlertCircle className="w-4 h-4 text-amber-600" />
              Assessment Limitations ({analysis.limitations.length})
            </span>
            {showLimitations ? (
              <ChevronUp className="w-4 h-4 text-amber-600" />
            ) : (
              <ChevronDown className="w-4 h-4 text-amber-600" />
            )}
          </button>

          {showLimitations && (
            <div className="p-4 bg-white/80 border-t border-amber-200">
              <ul className="space-y-2 text-xs sm:text-sm text-amber-900/90 list-disc list-inside leading-relaxed">
                {analysis.limitations.map((limit, i) => (
                  <li key={i}>
                    <span>{limit}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
