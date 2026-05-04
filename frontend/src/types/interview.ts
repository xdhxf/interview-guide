// 面试相关类型定义

export interface InterviewSession {
  sessionId: string;
  resumeText: string;
  totalQuestions: number;
  currentQuestionIndex: number;
  questions: InterviewQuestion[];
  status: 'CREATED' | 'IN_PROGRESS' | 'COMPLETED' | 'EVALUATED';
}

export interface InterviewQuestion {
  questionIndex: number;
  question: string;
  type: QuestionType;
  category: string;
  userAnswer: string | null;
  score: number | null;
  feedback: string | null;
}

export type QuestionType = 
  | 'PROJECT' 
  | 'JAVA_BASIC' 
  | 'JAVA_COLLECTION' 
  | 'JAVA_CONCURRENT' 
  | 'MYSQL' 
  | 'REDIS' 
  | 'SPRING' 
  | 'SPRING_BOOT';

export interface CreateInterviewRequest {
  resumeText: string;
  questionCount: number;
  resumeId?: number;
  forceCreate?: boolean;  // 是否强制创建新会话（忽略未完成的会话）
  /** 意向公司；与 targetPosition 同时有内容时后端会联网检索岗位公开信息 */
  targetCompany?: string;
  /** 意向岗位 */
  targetPosition?: string;
}

export interface SubmitAnswerRequest {
  sessionId: string;
  questionIndex: number;
  answer: string;
}

export interface SubmitAnswerResponse {
  hasNextQuestion: boolean;
  nextQuestion: InterviewQuestion | null;
  currentIndex: number;
  totalQuestions: number;
}

export interface CurrentQuestionResponse {
  completed: boolean;
  question?: InterviewQuestion;
  message?: string;
}

export interface InterviewReport {
  sessionId: string;
  totalQuestions: number;
  overallScore: number;
  categoryScores: CategoryScore[];
  questionDetails: QuestionEvaluation[];
  overallFeedback: string;
  strengths: string[];
  improvements: string[];
  referenceAnswers: ReferenceAnswer[];
}

export interface CategoryScore {
  category: string;
  score: number;
  questionCount: number;
}

export interface QuestionEvaluation {
  questionIndex: number;
  question: string;
  category: string;
  userAnswer: string;
  score: number;
  feedback: string;
}

export interface ReferenceAnswer {
  questionIndex: number;
  question: string;
  referenceAnswer: string;
  keyPoints: string[];
}

/** 单题即时评估：四维度 + 知识点分 + 智能体路由信号 */
export interface AnswerEvaluationNextStepHints {
  needKnowledgeSupplement: boolean;
  weakFoundation: boolean;
  logicDisorganized: boolean;
  suggestSimplerQuestion: boolean;
  suggestedRagQueries: string[];
}

export interface InterviewAnswerEvaluation {
  questionIndex: number;
  category: string;
  questionType: string;
  professionalismScore: number;
  logicScore: number;
  completenessScore: number;
  rhetoricScore: number;
  categoryKnowledgeScore: number;
  gaps: string[];
  answerVulnerabilities: string[];
  optimizedAnswerScript: string;
  knowledgeBaseContextUsed: boolean;
  nextStepHints: AnswerEvaluationNextStepHints;
}

export interface EvaluateAnswerRequest {
  questionIndex: number;
  answerOverride?: string;
  knowledgeBaseIds?: number[];
}
