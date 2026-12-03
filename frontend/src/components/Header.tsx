import React from 'react';
import { Settings, ShieldAlert, Sparkles, Activity } from 'lucide-react';
import { ConfigStatus } from '../types';

interface HeaderProps {
  configStatus: ConfigStatus | null;
  onSettingsClick: () => void;
}

export const Header: React.FC<HeaderProps> = ({ configStatus, onSettingsClick }) => {
  const isDemo = !configStatus || configStatus.app_mode === 'demo';

  return (
    <header className="bg-white border-b border-gray-200 sticky top-0 z-30 shadow-xs">
      <div className="max-w-6xl mx-auto px-4 sm:px-6 lg:px-8 py-4">
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
          {/* Brand & Title */}
          <div className="flex items-start sm:items-center gap-3">
            <div className="p-2.5 bg-indigo-50 border border-indigo-100 rounded-xl text-indigo-600 shadow-xs shrink-0 mt-0.5 sm:mt-0">
              <ShieldAlert className="w-6 h-6 text-indigo-600" aria-hidden="true" />
            </div>
            <div>
              <div className="flex items-center gap-2 flex-wrap">
                <h1 className="text-xl sm:text-2xl font-bold text-slate-800 tracking-tight">
                  Haryanvi Fraud Risk Analyzer
                </h1>
                {isDemo ? (
                  <span
                    className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200"
                    title="Running in Demo Mode without external API keys"
                  >
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500 animate-pulse" />
                    Demo Mode
                  </span>
                ) : (
                  <span
                    className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-blue-50 text-blue-700 border border-blue-200"
                    title="Live Backend Services Connected"
                  >
                    <span className="w-1.5 h-1.5 rounded-full bg-blue-500" />
                    Connected
                  </span>
                )}
              </div>
              <p className="text-xs sm:text-sm text-slate-500 mt-0.5">
                AI-assisted speech translation and risk indicator assessment for regional dialects
              </p>
            </div>
          </div>

          {/* Action buttons */}
          <div className="flex items-center self-end sm:self-auto gap-2">
            <button
              type="button"
              onClick={onSettingsClick}
              aria-label="System Settings & Configuration"
              title="System Configuration"
              className="inline-flex items-center gap-1.5 px-3 py-2 text-sm font-medium text-slate-700 bg-white border border-gray-200 rounded-lg hover:bg-gray-50 hover:text-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 transition-all duration-200 shadow-2xs"
            >
              <Settings className="w-4 h-4 text-slate-500" aria-hidden="true" />
              <span className="hidden md:inline">Configuration</span>
            </button>
          </div>
        </div>
      </div>
    </header>
  );
};
