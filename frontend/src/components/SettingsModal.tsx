import React, { useEffect } from 'react';
import {
  X,
  Sliders,
  Cpu,
  Languages,
  Bot,
  FileCode,
  Globe,
  Info,
  CheckCircle2,
  XCircle,
  AlertTriangle,
} from 'lucide-react';
import { ConfigStatus } from '../types';

interface SettingsModalProps {
  configStatus: ConfigStatus | null;
  onClose: () => void;
  isOpen: boolean;
}

export const SettingsModal: React.FC<SettingsModalProps> = ({
  configStatus,
  onClose,
  isOpen,
}) => {
  // Close on Escape key
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        onClose();
      }
    };
    if (isOpen) {
      window.addEventListener('keydown', handleKeyDown);
    }
    return () => {
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const currentMode = configStatus?.app_mode || 'demo';
  const bhashiniReady = Boolean(configStatus?.bhashini_configured);
  const llmReady = Boolean(configStatus?.llm_configured);
  const promptReady = configStatus?.prompt_configured ?? true;
  const llmProvider = configStatus?.llm_provider || 'Mock Provider (Demo)';
  const sourceLang = configStatus?.source_language || 'hi';
  const targetLang = configStatus?.target_language || 'en';

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="settings-modal-title"
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-900/50 backdrop-blur-xs animate-in fade-in duration-200"
      onClick={onClose}
    >
      <div
        className="bg-white rounded-2xl shadow-xl border border-gray-200 w-full max-w-lg overflow-hidden animate-in zoom-in-95 duration-200"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Modal Header */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-gray-100 bg-gray-50/50">
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-indigo-50 text-indigo-600 rounded-lg">
              <Sliders className="w-5 h-5 text-indigo-600" />
            </div>
            <div>
              <h3 id="settings-modal-title" className="text-base font-bold text-slate-800">
                System Configuration
              </h3>
              <p className="text-xs text-slate-500">Active environment status & service pipeline</p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="p-1.5 text-slate-400 hover:text-slate-600 hover:bg-gray-100 rounded-lg transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Modal Body */}
        <div className="p-6 space-y-4">
          <div className="divide-y divide-gray-100 rounded-xl border border-gray-100 bg-white shadow-2xs overflow-hidden">
            {/* App Mode */}
            <div className="flex items-center justify-between p-3.5">
              <div className="flex items-center gap-3">
                <Cpu className="w-4 h-4 text-slate-400 shrink-0" />
                <div>
                  <span className="text-xs font-semibold text-slate-700 block">App Mode</span>
                  <span className="text-2xs text-slate-400">Runtime environment execution mode</span>
                </div>
              </div>
              <span className="badge bg-indigo-50 text-indigo-700 border border-indigo-200 font-mono text-2xs uppercase">
                {currentMode}
              </span>
            </div>

            {/* Bhashini API */}
            <div className="flex items-center justify-between p-3.5">
              <div className="flex items-center gap-3">
                <Languages className="w-4 h-4 text-slate-400 shrink-0" />
                <div>
                  <span className="text-xs font-semibold text-slate-700 block">Bhashini API</span>
                  <span className="text-2xs text-slate-400">Government speech translation pipeline</span>
                </div>
              </div>
              <div className="flex items-center gap-1.5">
                {bhashiniReady ? (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700 bg-emerald-50 px-2.5 py-0.5 rounded-full border border-emerald-200">
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                    Configured
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-amber-700 bg-amber-50 px-2.5 py-0.5 rounded-full border border-amber-200">
                    <span className="w-1.5 h-1.5 rounded-full bg-amber-500" />
                    Pending (Demo)
                  </span>
                )}
              </div>
            </div>

            {/* LLM Provider */}
            <div className="flex items-center justify-between p-3.5">
              <div className="flex items-center gap-3">
                <Bot className="w-4 h-4 text-slate-400 shrink-0" />
                <div>
                  <span className="text-xs font-semibold text-slate-700 block">LLM Provider</span>
                  <span className="text-2xs text-slate-400">{llmProvider}</span>
                </div>
              </div>
              <div className="flex items-center gap-1.5">
                {llmReady ? (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700 bg-emerald-50 px-2.5 py-0.5 rounded-full border border-emerald-200">
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                    Active
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-slate-600 bg-gray-100 px-2.5 py-0.5 rounded-full border border-gray-200">
                    <span className="w-1.5 h-1.5 rounded-full bg-slate-400" />
                    Mock Engine
                  </span>
                )}
              </div>
            </div>

            {/* Analysis Prompt */}
            <div className="flex items-center justify-between p-3.5">
              <div className="flex items-center gap-3">
                <FileCode className="w-4 h-4 text-slate-400 shrink-0" />
                <div>
                  <span className="text-xs font-semibold text-slate-700 block">Analysis Prompt</span>
                  <span className="text-2xs text-slate-400">Customized system evaluation rules</span>
                </div>
              </div>
              <div className="flex items-center gap-1.5">
                {promptReady ? (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-emerald-700 bg-emerald-50 px-2.5 py-0.5 rounded-full border border-emerald-200">
                    <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600" />
                    Configured
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1 text-xs font-medium text-amber-700 bg-amber-50 px-2.5 py-0.5 rounded-full border border-amber-200">
                    <AlertTriangle className="w-3.5 h-3.5 text-amber-600" />
                    Placeholder
                  </span>
                )}
              </div>
            </div>

            {/* Source & Target Language */}
            <div className="flex items-center justify-between p-3.5">
              <div className="flex items-center gap-3">
                <Globe className="w-4 h-4 text-slate-400 shrink-0" />
                <div>
                  <span className="text-xs font-semibold text-slate-700 block">Languages</span>
                  <span className="text-2xs text-slate-400">Translation route</span>
                </div>
              </div>
              <div className="flex items-center gap-1 font-mono text-xs">
                <span className="bg-slate-100 text-slate-700 px-2 py-0.5 rounded border border-gray-200">
                  {sourceLang}
                </span>
                <span className="text-slate-400">→</span>
                <span className="bg-slate-100 text-slate-700 px-2 py-0.5 rounded border border-gray-200">
                  {targetLang}
                </span>
              </div>
            </div>
          </div>

          {/* Privacy & Setup Notice */}
          <div className="p-3.5 bg-slate-50 border border-slate-200 rounded-xl flex items-start gap-2.5 text-xs text-slate-600">
            <Info className="w-4 h-4 text-indigo-600 shrink-0 mt-0.5" />
            <div className="space-y-1">
              <p>
                Configure credentials and model keys in your root <code className="bg-slate-200/70 px-1 py-0.2 rounded font-mono text-2xs">.env</code> file.
                See <code className="bg-slate-200/70 px-1 py-0.2 rounded font-mono text-2xs">README.md</code> for setup instructions.
              </p>
              <p className="text-2xs text-slate-400">
                Security guarantee: Secret API keys and tokens are never transferred to the browser client.
              </p>
            </div>
          </div>
        </div>

        {/* Modal Footer */}
        <div className="flex items-center justify-end px-6 py-3 border-t border-gray-100 bg-gray-50/50">
          <button
            type="button"
            onClick={onClose}
            className="btn-secondary text-xs px-4 py-2 font-medium"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};
