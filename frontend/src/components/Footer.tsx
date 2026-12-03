import React from 'react';
import { AlertCircle, Shield } from 'lucide-react';

export const Footer: React.FC = () => {
  const currentYear = new Date().getFullYear();

  return (
    <footer className="mt-12 border-t border-gray-200 bg-white/60 py-8">
      <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 space-y-4 text-center">
        {/* Advisory Box */}
        <div className="inline-flex items-start gap-2.5 max-w-3xl mx-auto p-4 bg-slate-50 border border-slate-200 rounded-xl text-left text-xs text-slate-500 leading-relaxed">
          <AlertCircle className="w-4 h-4 text-slate-400 shrink-0 mt-0.5" />
          <p>
            <strong className="text-slate-700 font-medium">Important Advisory: </strong>
            This tool provides preliminary content-based risk assessment only. It does not determine
            truth, deception, or fraud with certainty. Important financial, legal, or safety
            decisions require independent professional verification.
          </p>
        </div>

        {/* Copyright and Meta */}
        <div className="flex flex-col sm:flex-row items-center justify-between text-xs text-slate-400 pt-2 gap-2">
          <p>© {currentYear} Haryanvi Fraud Risk Analyzer. All rights reserved.</p>
          <div className="flex items-center gap-1.5 text-slate-500">
            <Shield className="w-3.5 h-3.5 text-indigo-500" />
            <span>Dialect Speech AI & Fraud Indicator System</span>
          </div>
        </div>
      </div>
    </footer>
  );
};
