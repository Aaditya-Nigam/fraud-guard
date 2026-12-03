export enum RiskLevel {
  LOW = 'LOW',
  MEDIUM = 'MEDIUM',
  HIGH = 'HIGH',
  UNKNOWN = 'UNKNOWN',
}

export enum AssessmentCategory {
  POTENTIAL_FRAUD_INDICATORS = 'POTENTIAL_FRAUD_INDICATORS',
  NO_CLEAR_INDICATORS = 'NO_CLEAR_INDICATORS',
  INCONCLUSIVE = 'INCONCLUSIVE',
}

export interface HealthResponse {
  status: string;
  mode: string;
  timestamp: string;
}

export interface ConfigStatus {
  app_mode: string;
  bhashini_configured: boolean;
  llm_configured: boolean;
  llm_provider: string;
  prompt_configured: boolean;
  source_language: string;
  target_language: string;
}

export interface TranslationResponse {
  source_text: string;
  translated_text: string;
  is_demo: boolean;
  confidence: number | null;
}

export interface FlaggedStatement {
  statement: string;
  evidence: string;
  explanation: string;
  severity: RiskLevel;
}

export interface AnalysisResponse {
  assessment: AssessmentCategory;
  risk_level: RiskLevel;
  summary: string;
  flagged_statements: FlaggedStatement[];
  missing_information: string[];
  alternative_explanations: string[];
  suggested_questions: string[];
  limitations: string[];
  is_demo: boolean;
  prompt_configured: boolean;
  timestamp: string;
}

export interface ProcessResponse {
  translation: TranslationResponse | null;
  analysis: AnalysisResponse | null;
  stages: Record<string, string>;
  error: string | null;
}

export type ProcessingStage = 'idle' | 'uploading' | 'translating' | 'translated' | 'analyzing' | 'complete' | 'error';

export interface HistoryEntry {
  id: string;
  timestamp: Date;
  translation: TranslationResponse;
  analysis: AnalysisResponse | null;
  audioFileName?: string;
}
