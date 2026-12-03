import {
  HealthResponse,
  ConfigStatus,
  TranslationResponse,
  AnalysisResponse,
  ProcessResponse,
  RiskLevel,
  AssessmentCategory,
} from '../types';

const API_BASE = '/api';

// Realistic mock data used as fallback when backend is running in offline demo mode
const DEMO_CONFIG: ConfigStatus = {
  app_mode: 'demo',
  bhashini_configured: false,
  llm_configured: false,
  llm_provider: 'Mock Provider (Demo)',
  prompt_configured: true,
  source_language: 'hi',
  target_language: 'en',
};

const DEMO_TRANSLATION: TranslationResponse = {
  source_text: 'तू घबरा मत भाई, बस अपना OTP बता दे अर बैंक का नंबर। सारा काम 5 मिनट में हो जावेगा। किसे ने मत बताइये।',
  translated_text: "Don't worry brother, just tell me your OTP and bank account number. The whole work will be done in 5 minutes. Do not tell anyone.",
  is_demo: true,
  confidence: 0.94,
};

const DEMO_ANALYSIS: AnalysisResponse = {
  assessment: AssessmentCategory.POTENTIAL_FRAUD_INDICATORS,
  risk_level: RiskLevel.HIGH,
  summary:
    'The speaker requests sensitive one-time credentials (OTP) and bank account details while actively urging urgency and demanding secrecy. These are hallmark indicators of financial imposter fraud.',
  flagged_statements: [
    {
      statement: 'Direct request for OTP and bank account number',
      evidence: 'just tell me your OTP and bank account number',
      explanation:
        'Authorized bank officials and legitimate automated services never solicit one-time verification passwords over the phone.',
      severity: RiskLevel.HIGH,
    },
    {
      statement: 'Manufactured urgency and false assurance',
      evidence: "Don't worry brother... whole work will be done in 5 minutes",
      explanation:
        'Fraudsters create psychological pressure and false reassurance to force immediate compliance before the victim can reflect.',
      severity: RiskLevel.MEDIUM,
    },
    {
      statement: 'Explicit demand for secrecy/isolation',
      evidence: 'Do not tell anyone',
      explanation:
        'Scammers frequently instruct targets to keep transactions secret to prevent intervention by family members or bank personnel.',
      severity: RiskLevel.HIGH,
    },
  ],
  missing_information: [
    'Official caller identification, badge number, or employee reference',
    'Specific transaction ID or formal bank notice necessitating this call',
    'Verification through the bank’s published customer service phone number',
  ],
  alternative_explanations: [
    'An informal attempt by an acquaintance to assist with digital payment setup, although sharing OTPs remains hazardous regardless of relationship.',
  ],
  suggested_questions: [
    'What department of the bank are you calling from, and what is your official employee ID?',
    'Can I disconnect and call back on the official customer care number listed on the back of my card?',
    'Why is an OTP required on this phone call when official communications state never to disclose OTPs?',
  ],
  limitations: [
    'Analysis is performed strictly on translated textual transcripts; vocal pitch, background noise, and emotional inflection are not evaluated.',
    'Haryanvi dialectal expressions may have subtle contextual meanings not fully captured by direct translation.',
    'This assessment does not provide definitive legal or criminal determination.',
  ],
  is_demo: true,
  prompt_configured: true,
  timestamp: new Date().toISOString(),
};

/**
 * Helper to process HTTP responses and parse errors properly
 */
async function handleResponse<T>(response: Response): Promise<T> {
  if (!response.ok) {
    let errorDetail = `HTTP ${response.status}: ${response.statusText}`;
    try {
      const errorData = await response.json();
      if (errorData.detail) {
        errorDetail =
          typeof errorData.detail === 'string'
            ? errorData.detail
            : JSON.stringify(errorData.detail);
      }
    } catch {
      // Non-JSON response, retain HTTP error message
    }
    throw new Error(errorDetail);
  }
  return response.json();
}

/**
 * Health check endpoint
 */
export async function checkHealth(): Promise<HealthResponse> {
  try {
    const res = await fetch(`${API_BASE}/health`);
    return await handleResponse<HealthResponse>(res);
  } catch (err: unknown) {
    if (err instanceof TypeError && err.message.includes('fetch')) {
      // Offline fallback
      return {
        status: 'ok',
        mode: 'demo (client fallback)',
        timestamp: new Date().toISOString(),
      };
    }
    throw new Error(err instanceof Error ? err.message : 'Failed to check server health');
  }
}

/**
 * Fetch configuration status (safe, no secrets)
 */
export async function getConfigStatus(): Promise<ConfigStatus> {
  try {
    const res = await fetch(`${API_BASE}/config/status`);
    return await handleResponse<ConfigStatus>(res);
  } catch (err: unknown) {
    if (err instanceof TypeError && err.message.includes('fetch')) {
      return DEMO_CONFIG;
    }
    throw new Error(err instanceof Error ? err.message : 'Failed to fetch config status');
  }
}

/**
 * Upload audio file for ASR transcription and translation to English
 */
export async function translateAudio(file: File | Blob): Promise<TranslationResponse> {
  const formData = new FormData();
  const fileName = (file as File).name || 'recording.webm';
  formData.append('file', file, fileName);

  try {
    const res = await fetch(`${API_BASE}/audio/translate`, {
      method: 'POST',
      body: formData,
    });
    return await handleResponse<TranslationResponse>(res);
  } catch (err: unknown) {
    if (err instanceof TypeError && err.message.includes('fetch')) {
      return {
        ...DEMO_TRANSLATION,
        source_text: `[Recorded Audio: ${fileName}] तू घबरा मत भाई, बस अपना OTP बता दे अर बैंक का नंबर। सारा काम 5 मिनट में हो जावेगा। किसे ने मत बताइये।`,
      };
    }
    throw new Error(err instanceof Error ? err.message : 'Audio translation request failed');
  }
}

/**
 * Analyze an English transcript for fraud indicators
 */
export async function analyzeTranscript(
  transcript: string,
  isEdited: boolean = false
): Promise<AnalysisResponse> {
  if (!transcript || transcript.trim().length === 0) {
    throw new Error('Transcript cannot be empty for analysis');
  }

  try {
    const res = await fetch(`${API_BASE}/analyze`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        transcript: transcript.trim(),
        is_edited: isEdited,
      }),
    });
    return await handleResponse<AnalysisResponse>(res);
  } catch (err: unknown) {
    if (err instanceof TypeError && err.message.includes('fetch')) {
      // In offline demo mode, produce contextualized analysis based on text
      const lower = transcript.toLowerCase();
      const hasOtpOrBank = lower.includes('otp') || lower.includes('bank') || lower.includes('password') || lower.includes('card');
      
      return {
        ...DEMO_ANALYSIS,
        assessment: hasOtpOrBank
          ? AssessmentCategory.POTENTIAL_FRAUD_INDICATORS
          : AssessmentCategory.NO_CLEAR_INDICATORS,
        risk_level: hasOtpOrBank ? RiskLevel.HIGH : RiskLevel.LOW,
        summary: hasOtpOrBank
          ? DEMO_ANALYSIS.summary
          : 'No explicit suspicious financial indicators or coercion patterns were detected in the provided transcript.',
        flagged_statements: hasOtpOrBank ? DEMO_ANALYSIS.flagged_statements : [],
        timestamp: new Date().toISOString(),
      };
    }
    throw new Error(err instanceof Error ? err.message : 'Transcript analysis request failed');
  }
}

/**
 * End-to-end processing: upload audio -> translate -> analyze
 */
export async function processAudio(file: File | Blob): Promise<ProcessResponse> {
  const formData = new FormData();
  const fileName = (file as File).name || 'recording.webm';
  formData.append('file', file, fileName);

  try {
    const res = await fetch(`${API_BASE}/process`, {
      method: 'POST',
      body: formData,
    });
    return await handleResponse<ProcessResponse>(res);
  } catch (err: unknown) {
    if (err instanceof TypeError && err.message.includes('fetch')) {
      const translation = {
        ...DEMO_TRANSLATION,
        source_text: `[Recorded Audio: ${fileName}] तू घबरा मत भाई, बस अपना OTP बता दे अर बैंक का नंबर। सारा काम 5 मिनट में हो जावेगा। किसे ने मत बताइये।`,
      };
      return {
        translation,
        analysis: DEMO_ANALYSIS,
        stages: {
          audio_validation: 'completed',
          asr: 'completed',
          translation: 'completed',
          analysis: 'completed',
        },
        error: null,
      };
    }
    throw new Error(err instanceof Error ? err.message : 'End-to-end audio processing failed');
  }
}
