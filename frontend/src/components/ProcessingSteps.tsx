import React from 'react';
import {
  CheckCircle,
  Languages,
  FileText,
  Brain,
  Shield,
  Loader2,
  AlertCircle,
  Check,
} from 'lucide-react';
import { ProcessingStage } from '../types';

interface ProcessingStepsProps {
  stage: ProcessingStage;
}

type StepStatus = 'pending' | 'active' | 'done' | 'error';

interface StepDef {
  id: number;
  name: string;
  description: string;
  icon: React.ComponentType<{ className?: string }>;
}

const STEPS: StepDef[] = [
  {
    id: 1,
    name: 'Audio Received',
    description: 'Input audio stream captured and validated',
    icon: CheckCircle,
  },
  {
    id: 2,
    name: 'Speech Processing',
    description: 'Regional ASR model acoustic transcription',
    icon: Languages,
  },
  {
    id: 3,
    name: 'Translation Complete',
    description: 'Dialect transcript rendered into English',
    icon: FileText,
  },
  {
    id: 4,
    name: 'Analyzing Content',
    description: 'LLM evaluating potential fraud indicators',
    icon: Brain,
  },
  {
    id: 5,
    name: 'Results Ready',
    description: 'Structured risk report & evidence generated',
    icon: Shield,
  },
];

export const ProcessingSteps: React.FC<ProcessingStepsProps> = ({ stage }) => {
  const getStepStatus = (stepId: number): StepStatus => {
    switch (stage) {
      case 'idle':
        return 'pending';

      case 'uploading':
        if (stepId === 1) return 'active';
        return 'pending';

      case 'translating':
        if (stepId === 1) return 'done';
        if (stepId === 2) return 'active';
        return 'pending';

      case 'translated':
        if (stepId <= 3) return 'done';
        return 'pending';

      case 'analyzing':
        if (stepId <= 3) return 'done';
        if (stepId === 4) return 'active';
        return 'pending';

      case 'complete':
        return 'done';

      case 'error':
        // Highlight active point of error
        if (stepId === 1) return 'error';
        return 'pending';

      default:
        return 'pending';
    }
  };

  return (
    <div className="card space-y-4">
      <div className="border-b border-gray-100 pb-3">
        <h3 className="text-base font-semibold text-slate-800">Processing Workflow</h3>
        <p className="text-xs text-slate-500">Live progress of speech pipeline and risk evaluation</p>
      </div>

      <div className="relative pl-2 sm:pl-4 py-2">
        {STEPS.map((step, index) => {
          const status = getStepStatus(step.id);
          const isLast = index === STEPS.length - 1;
          const StepIcon = step.icon;

          return (
            <div key={step.id} className="relative flex items-start gap-3 sm:gap-4 pb-6 last:pb-0">
              {/* Vertical connecting line */}
              {!isLast && (
                <div
                  aria-hidden="true"
                  className={`absolute left-[1.15rem] sm:left-[1.65rem] top-8 bottom-0 w-0.5 transition-colors duration-300 ${
                    status === 'done' ? 'bg-emerald-400' : 'bg-gray-200'
                  }`}
                />
              )}

              {/* Status Icon Circle */}
              <div
                className={`relative z-10 w-8 h-8 sm:w-9 sm:h-9 rounded-full flex items-center justify-center shrink-0 border transition-all duration-300 ${
                  status === 'pending'
                    ? 'bg-gray-100 border-gray-300 text-gray-400'
                    : status === 'active'
                    ? 'bg-indigo-50 border-indigo-500 text-indigo-600 ring-4 ring-indigo-100'
                    : status === 'done'
                    ? 'bg-emerald-50 border-emerald-500 text-emerald-600'
                    : 'bg-rose-50 border-rose-500 text-rose-600 ring-4 ring-rose-100'
                }`}
              >
                {status === 'active' ? (
                  <Loader2 className="w-4 h-4 animate-spin text-indigo-600" />
                ) : status === 'done' ? (
                  <Check className="w-4 h-4 text-emerald-600 stroke-[2.5]" />
                ) : status === 'error' ? (
                  <AlertCircle className="w-4 h-4 text-rose-600" />
                ) : (
                  <StepIcon className="w-4 h-4 text-gray-400" />
                )}
              </div>

              {/* Text metadata */}
              <div className="flex-1 pt-1 min-w-0">
                <div className="flex items-center gap-2">
                  <p
                    className={`text-sm font-medium transition-colors ${
                      status === 'active'
                        ? 'text-indigo-900 font-semibold'
                        : status === 'done'
                        ? 'text-slate-800'
                        : status === 'error'
                        ? 'text-rose-700 font-semibold'
                        : 'text-slate-400'
                    }`}
                  >
                    {step.name}
                  </p>
                  {status === 'active' && (
                    <span className="text-2xs font-semibold px-2 py-0.5 rounded-full bg-indigo-100 text-indigo-700 animate-pulse">
                      In progress
                    </span>
                  )}
                  {status === 'done' && (
                    <span className="text-2xs font-medium text-emerald-600">Done</span>
                  )}
                </div>
                <p
                  className={`text-xs mt-0.5 ${
                    status === 'pending' ? 'text-gray-400' : 'text-slate-500'
                  }`}
                >
                  {step.description}
                </p>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};
