import {useMemo, useRef} from 'react';
import {motion} from 'framer-motion';
import {Virtuoso, type VirtuosoHandle} from 'react-virtuoso';
import type {InterviewAnswerEvaluation, InterviewQuestion, InterviewSession} from '../types/interview';
import {Send, User} from 'lucide-react';

interface Message {
  type: 'interviewer' | 'user' | 'coach';
  content?: string;
  category?: string;
  questionIndex?: number;
  evaluation?: InterviewAnswerEvaluation;
}

interface InterviewChatPanelProps {
  session: InterviewSession;
  currentQuestion: InterviewQuestion | null;
  messages: Message[];
  answer: string;
  onAnswerChange: (answer: string) => void;
  onSubmit: () => void;
  onCompleteEarly: () => void;
  isSubmitting: boolean;
  showCompleteConfirm: boolean;
  onShowCompleteConfirm: (show: boolean) => void;
}

/**
 * 面试聊天面板组件
 */
export default function InterviewChatPanel({
  session,
  currentQuestion,
  messages,
  answer,
  onAnswerChange,
  onSubmit,
  // onCompleteEarly, // 暂时未使用
  isSubmitting,
  // showCompleteConfirm, // 暂时未使用
  onShowCompleteConfirm
}: InterviewChatPanelProps) {
  const virtuosoRef = useRef<VirtuosoHandle>(null);

  const progress = useMemo(() => {
    if (!session || !currentQuestion) return 0;
    return ((currentQuestion.questionIndex + 1) / session.totalQuestions) * 100;
  }, [session, currentQuestion]);

  const handleKeyPress = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter' && (e.metaKey || e.ctrlKey)) {
      onSubmit();
    }
  };

  return (
    <div className="flex flex-col h-[calc(100vh-200px)] max-w-4xl mx-auto">
      {/* 进度条 */}
        <div
            className="bg-white dark:bg-slate-800 rounded-2xl p-6 mb-4 shadow-sm dark:shadow-slate-900/50 border border-slate-100 dark:border-slate-700">
        <div className="flex items-center justify-between mb-3">
          <span className="text-sm font-semibold text-slate-700 dark:text-slate-300">
            题目 {currentQuestion ? currentQuestion.questionIndex + 1 : 0} / {session.totalQuestions}
          </span>
            <span className="text-sm text-slate-500 dark:text-slate-400">
            {Math.round(progress)}%
          </span>
        </div>
            <div className="h-2 bg-slate-200 dark:bg-slate-700 rounded-full overflow-hidden">
          <motion.div
            className="h-full bg-gradient-to-r from-primary-500 to-primary-600 rounded-full"
            initial={{ width: 0 }}
            animate={{ width: `${progress}%` }}
            transition={{ duration: 0.3 }}
          />
        </div>
      </div>

      {/* 聊天区域 */}
        <div
            className="flex-1 bg-white dark:bg-slate-800 rounded-2xl shadow-sm dark:shadow-slate-900/50 overflow-hidden flex flex-col min-h-0 border border-slate-100 dark:border-slate-700">
        <Virtuoso
          ref={virtuosoRef}
          data={messages}
          initialTopMostItemIndex={messages.length - 1}
          followOutput="smooth"
          className="flex-1"
          itemContent={(_index, msg) => (
            <div className="pb-4 px-6 first:pt-6">
              <MessageBubble message={msg} />
            </div>
          )}
        />

        {/* 输入区域 */}
            <div className="border-t border-slate-200 dark:border-slate-600 p-4 bg-slate-50 dark:bg-slate-700/50">
          <div className="flex gap-3">
            <textarea
              value={answer}
              onChange={(e) => onAnswerChange(e.target.value)}
              onKeyDown={handleKeyPress}
              placeholder="输入你的回答... (Ctrl/Cmd + Enter 提交)"
              className="flex-1 px-4 py-3 border border-slate-300 dark:border-slate-500 rounded-xl focus:outline-none focus:ring-2 focus:ring-primary-500 focus:border-transparent resize-none bg-white dark:bg-slate-800 text-slate-900 dark:text-white placeholder-slate-400 dark:placeholder-slate-500"
              rows={3}
              disabled={isSubmitting}
            />
            <div className="flex flex-col gap-2">
              <motion.button
                onClick={onSubmit}
                disabled={!answer.trim() || isSubmitting}
                className="px-6 py-3 bg-primary-500 text-white rounded-xl font-medium hover:bg-primary-600 transition-colors disabled:opacity-50 disabled:cursor-not-allowed flex items-center gap-2"
                whileHover={{ scale: isSubmitting || !answer.trim() ? 1 : 1.02 }}
                whileTap={{ scale: isSubmitting || !answer.trim() ? 1 : 0.98 }}
              >
                {isSubmitting ? (
                  <>
                    <motion.div
                      className="w-4 h-4 border-2 border-white border-t-transparent rounded-full"
                      animate={{ rotate: 360 }}
                      transition={{ duration: 1, repeat: Infinity, ease: "linear" }}
                    />
                    提交中
                  </>
                ) : (
                  <>
                    <Send className="w-4 h-4" />
                    提交
                  </>
                )}
              </motion.button>
              <motion.button
                onClick={() => onShowCompleteConfirm(true)}
                disabled={isSubmitting}
                className="px-6 py-3 bg-slate-200 dark:bg-slate-600 text-slate-700 dark:text-slate-200 rounded-xl font-medium hover:bg-slate-300 dark:hover:bg-slate-500 transition-colors disabled:opacity-50 disabled:cursor-not-allowed text-sm"
                whileHover={{ scale: isSubmitting ? 1 : 1.02 }}
                whileTap={{ scale: isSubmitting ? 1 : 0.98 }}
              >
                提前交卷
              </motion.button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

// 消息气泡组件
function MessageBubble({ message }: { message: Message }) {
  if (message.type === 'coach' && message.evaluation) {
    return <CoachEvaluationBubble evaluation={message.evaluation} />;
  }

  if (message.type === 'interviewer') {
    return (
      <motion.div
        initial={{ opacity: 0, x: -20 }}
        animate={{ opacity: 1, x: 0 }}
        className="flex items-start gap-3"
      >
          <div
              className="w-8 h-8 bg-primary-100 dark:bg-primary-900/50 rounded-full flex items-center justify-center flex-shrink-0">
              <User className="w-4 h-4 text-primary-600 dark:text-primary-400"/>
        </div>
        <div className="flex-1">
          <div className="flex items-center gap-2 mb-1">
              <span className="text-sm font-semibold text-slate-700 dark:text-slate-300">面试官</span>
            {message.category && (
                <span
                    className="px-2 py-0.5 bg-primary-50 dark:bg-primary-900/30 text-primary-600 dark:text-primary-400 text-xs rounded-full">
                {message.category}
              </span>
            )}
          </div>
            <div
                className="bg-slate-100 dark:bg-slate-700 rounded-2xl rounded-tl-none p-4 text-slate-800 dark:text-slate-200 leading-relaxed">
            {message.content ?? ''}
          </div>
        </div>
      </motion.div>
    );
  }

  return (
    <motion.div
      initial={{ opacity: 0, x: 20 }}
      animate={{ opacity: 1, x: 0 }}
      className="flex items-start gap-3 justify-end"
    >
      <div className="flex-1 max-w-[80%]">
        <div className="bg-primary-500 text-white rounded-2xl rounded-tr-none p-4 leading-relaxed">
          {message.content ?? ''}
        </div>
      </div>
        <div
            className="w-8 h-8 bg-slate-200 dark:bg-slate-600 rounded-full flex items-center justify-center flex-shrink-0">
            <svg className="w-4 h-4 text-slate-600 dark:text-slate-300" viewBox="0 0 24 24" fill="none">
          <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" />
          <circle cx="12" cy="7" r="4" stroke="currentColor" strokeWidth="2" />
        </svg>
      </div>
    </motion.div>
  );
}

function CoachEvaluationBubble({ evaluation }: { evaluation: InterviewAnswerEvaluation }) {
  const h = evaluation.nextStepHints;
  const scoreRow = [
    { label: '专业度', v: evaluation.professionalismScore },
    { label: '逻辑', v: evaluation.logicScore },
    { label: '完整性', v: evaluation.completenessScore },
    { label: '话术', v: evaluation.rhetoricScore },
    { label: '知识点', v: evaluation.categoryKnowledgeScore }
  ];

  return (
    <motion.div
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      className="rounded-2xl border border-amber-200/80 dark:border-amber-700/50 bg-amber-50/90 dark:bg-amber-950/30 p-4 text-sm text-slate-800 dark:text-slate-200"
    >
      <div className="flex items-center gap-2 mb-3">
        <span className="font-semibold text-amber-900 dark:text-amber-200">答题点评</span>
        {evaluation.knowledgeBaseContextUsed && (
          <span className="text-xs px-2 py-0.5 rounded-full bg-amber-200/60 dark:bg-amber-800/40 text-amber-900 dark:text-amber-100">
            已结合知识库
          </span>
        )}
      </div>
      <div className="flex flex-wrap gap-2 mb-3">
        {scoreRow.map(({ label, v }) => (
          <span
            key={label}
            className="inline-flex items-center gap-1 px-2 py-1 rounded-lg bg-white/70 dark:bg-slate-800/80 text-xs font-medium"
          >
            {label}
            <span className="text-primary-600 dark:text-primary-400">{v}</span>
          </span>
        ))}
      </div>
      <div className="flex flex-wrap gap-1.5 mb-3 text-xs">
        {h.needKnowledgeSupplement && (
          <span className="px-2 py-0.5 rounded-md bg-orange-100 dark:bg-orange-900/40 text-orange-900 dark:text-orange-100">
            需补知识点
          </span>
        )}
        {h.weakFoundation && (
          <span className="px-2 py-0.5 rounded-md bg-red-100 dark:bg-red-900/40 text-red-900 dark:text-red-100">
            基础薄弱
          </span>
        )}
        {h.logicDisorganized && (
          <span className="px-2 py-0.5 rounded-md bg-rose-100 dark:bg-rose-900/40 text-rose-900 dark:text-rose-100">
            逻辑待梳理
          </span>
        )}
        {h.suggestSimplerQuestion && (
          <span className="px-2 py-0.5 rounded-md bg-violet-100 dark:bg-violet-900/40 text-violet-900 dark:text-violet-100">
            建议降难练习
          </span>
        )}
      </div>
      {evaluation.gaps.length > 0 && (
        <div className="mb-2">
          <div className="text-xs font-semibold text-slate-600 dark:text-slate-400 mb-1">遗漏 / 未说清</div>
          <ul className="list-disc list-inside text-xs space-y-0.5 opacity-95">
            {evaluation.gaps.map((g, i) => (
              <li key={i}>{g}</li>
            ))}
          </ul>
        </div>
      )}
      {evaluation.answerVulnerabilities.length > 0 && (
        <div className="mb-2">
          <div className="text-xs font-semibold text-slate-600 dark:text-slate-400 mb-1">回答漏洞</div>
          <ul className="list-disc list-inside text-xs space-y-0.5 opacity-95">
            {evaluation.answerVulnerabilities.map((g, i) => (
              <li key={i}>{g}</li>
            ))}
          </ul>
        </div>
      )}
      {h.suggestedRagQueries.length > 0 && (
        <div className="mb-2 text-xs">
          <span className="font-semibold text-slate-600 dark:text-slate-400">建议检索：</span>
          <span className="ml-1">{h.suggestedRagQueries.join('；')}</span>
        </div>
      )}
      {evaluation.optimizedAnswerScript && (
        <div className="mt-2 pt-2 border-t border-amber-200/60 dark:border-amber-800/40">
          <div className="text-xs font-semibold text-slate-600 dark:text-slate-400 mb-1">优化表述参考</div>
          <div className="text-xs leading-relaxed whitespace-pre-wrap rounded-lg bg-white/60 dark:bg-slate-900/40 p-3">
            {evaluation.optimizedAnswerScript}
          </div>
        </div>
      )}
    </motion.div>
  );
}
