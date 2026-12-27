import { createContext, useContext, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { RequestError } from './api';

const russian = {
  Language: 'Язык',
  Workspace: 'Обзор',
  Sessions: 'Сеансы',
  Resources: 'Ресурсы',
  Settings: 'Настройки',
  Online: 'В сети',
  Offline: 'Нет сети',
  'Set up Relay': 'Настройка Relay',
  'Sign in to Relay': 'Вход в Relay',
  'Create the owner account for this development host.': 'Создайте учётную запись владельца этого сервера.',
  'Access your private development workspace.': 'Войдите в свою закрытую рабочую среду.',
  'Setup token': 'Токен настройки',
  'Owner password': 'Пароль владельца',
  Password: 'Пароль',
  'Use the token from your host’s setup file and a password of at least 12 characters.':
    'Введите токен из файла настройки на сервере и придумайте пароль не короче 12 символов.',
  'Please wait…': 'Подождите…',
  'Create owner account': 'Создать учётную запись',
  'Sign in': 'Войти',
  'Password incorrect.': 'Неверный пароль.',
  'Private development workspace': 'Закрытая рабочая среда',
  'Relay is offline': 'Relay не в сети',
  'Connecting…': 'Подключение…',
  'Reconnect to your private network to continue.': 'Подключитесь к своей закрытой сети, чтобы продолжить.',
  'Try again': 'Повторить',
  'Skip to content': 'Перейти к содержимому',
  'Relay workspace': 'Рабочая среда Relay',
  Primary: 'Основная навигация',
  'Local host': 'Локальный сервер',
  'New terminal': 'Новый терминал',
  'Connection lost. Remote terminals can continue running.': 'Связь потеряна. Терминалы могут продолжать работать на сервере.',
  Retry: 'Повторить',
  'Development host': 'Сервер разработки',
  'Reading host information…': 'Загружаем сведения о сервере…',
  'Host information is unavailable.': 'Сведения о сервере недоступны.',
  'Active terminals': 'Активные терминалы',
  'Terminal sessions': 'Терминальные сеансы',
  Terminals: 'Терминалы',
  'Terminal name': 'Имя терминала',
  Shell: 'Терминал',
  Cancel: 'Отмена',
  'Starting…': 'Запускаем…',
  'Start terminal': 'Запустить терминал',
  'Loading terminal…': 'Загружаем терминал…',
  'No terminal open': 'Терминал не открыт',
  'Select a session or start a shell on your host.': 'Выберите сеанс или запустите новый терминал на сервере.',
  'Host details': 'Сведения о сервере',
  Hostname: 'Имя сервера',
  Platform: 'Платформа',
  Connection: 'Подключение',
  'Reading host details…': 'Загружаем сведения о сервере…',
  'Host details are unavailable.': 'Сведения о сервере недоступны.',
  'Host capabilities': 'Возможности сервера',
  'Persistent terminal': 'Возобновляемый терминал',
  Available: 'Доступно',
  'Not detected': 'Не обнаружено',
  'Server origin': 'Адрес сервера',
  Transport: 'Протокол',
  'Loopback HTTP': 'Локальный HTTP',
  Preferences: 'Настройки интерфейса',
  Appearance: 'Тема',
  System: 'Как в системе',
  'Graphite dark': 'Тёмная',
  Light: 'Светлая',
  'Terminal screen reader mode': 'Режим терминала для экранного диктора',
  Security: 'Безопасность',
  'Signing out closes this browser’s terminal connections. Your remote shells keep running.':
    'При выходе терминалы в браузере отключатся. Сеансы на сервере продолжат работать.',
  'Sign out': 'Выйти',
  'End terminal?': 'Завершить сеанс?',
  'Ending {name} stops its shell and foreground work.': 'Сеанс «{name}» и запущенные в нём активные команды будут остановлены.',
  'End terminal': 'Завершить сеанс',
  'Reading terminals…': 'Загружаем терминалы…',
  'Session list unavailable.': 'Список сеансов недоступен.',
  'No running terminals.': 'Нет активных терминалов.',
  'Terminal input': 'Ввод в терминале',
  'Terminal input is backed up. Wait for the connection to recover.': 'Ввод задерживается. Дождитесь восстановления связи.',
  'Paste up to 24 KB at a time.': 'Вставляйте не более 24 КБ за раз.',
  'Shell left running on the host.': 'Сеанс продолжает работать на сервере.',
  'Your sign-in expired.': 'Время входа истекло.',
  'Could not attach. Check connectivity or close another terminal view.':
    'Не удалось подключиться. Проверьте сеть или закройте этот терминал в другой вкладке.',
  'Reconnect to redraw the running shell.': 'Подключитесь снова, чтобы вернуться к сеансу.',
  'Connection lost. The shell can keep running.': 'Связь потеряна. Сеанс может продолжать работать на сервере.',
  'Select terminal text to copy.': 'Выделите текст в терминале, чтобы скопировать его.',
  'Selection copied.': 'Текст скопирован.',
  'Use your keyboard or system clipboard menu.': 'Используйте клавиатуру или системное меню буфера обмена.',
  'Back to terminals': 'К списку терминалов',
  Connecting: 'Подключение…',
  Connected: 'Подключено',
  Disconnecting: 'Отключение…',
  Disconnected: 'Отключено',
  Disconnect: 'Отключиться',
  Reconnect: 'Подключиться',
  'Exit full screen': 'Выйти из полноэкранного режима',
  'Full screen': 'На весь экран',
  'Terminal controls': 'Клавиши терминала',
  Escape: 'Клавиша Escape',
  'Send Tab': 'Клавиша Tab',
  'Left arrow': 'Стрелка влево',
  'Up arrow': 'Стрелка вверх',
  'Down arrow': 'Стрелка вниз',
  'Right arrow': 'Стрелка вправо',
  Copy: 'Копировать',
  Paste: 'Вставить',
  'Relay could not reach the host. Try reconnecting.': 'Relay не смог связаться с сервером. Попробуйте подключиться снова.',
  'Sign in to continue.': 'Войдите, чтобы продолжить.',
  'Access was denied. Refresh and try again.': 'Доступ запрещён. Обновите страницу и повторите попытку.',
  'Too many attempts. Try again in one minute.': 'Слишком много попыток. Попробуйте через минуту.',
  'The host operation is unavailable.': 'Операция на сервере недоступна.',
  'Request failed ({status}).': 'Ошибка запроса ({status}).',
  'Could not reach the local tmux server': 'Не удалось связаться с локальным сервером tmux.',
  'Use a session name of 1 to 64 characters': 'Введите имя сеанса длиной от 1 до 64 символов.',
  'The terminal session limit has been reached': 'Достигнут предел числа терминалов.',
  'tmux is not available': 'tmux недоступен.',
  'Terminal session not found': 'Терминальный сеанс не найден.',
  'Owner already exists': 'Учётная запись владельца уже создана.',
  'Try again in one minute': 'Попробуйте через минуту.',
  'Setup token rejected': 'Неверный токен настройки.',
  'Use a password of 12 to 256 characters': 'Введите пароль длиной от 12 до 256 символов.',
  'Create the private setup token file first': 'Сначала создайте файл с токеном настройки на сервере.',
  'Confirm that the terminal should be ended': 'Подтвердите завершение сеанса.',
  Projects: 'Проекты',
  Project: 'Проект',
  'Add project': 'Добавить проект',
  'Repository path': 'Путь к репозиторию',
  'Enter an absolute path or a path relative to the server’s project directory (your home folder by default).':
    'Укажите абсолютный путь или путь относительно папки проектов на сервере (по умолчанию — домашняя папка).',
  'Save project': 'Сохранить проект',
  'Loading projects…': 'Загружаем проекты…',
  'Projects are unavailable offline.': 'Проекты недоступны без сети.',
  'No saved projects.': 'Нет сохранённых проектов.',
  'Open project terminal': 'Терминал проекта',
  'Refresh Git': 'Обновить Git',
  'Remove project': 'Убрать проект',
  'Remove project?': 'Убрать проект из списка?',
  'Only the shortcut is removed. Files and running terminals are preserved.':
    'Проект исчезнет только из списка. Файлы и открытые терминалы сохранятся.',
  'Project terminals': 'Терминалы проекта',
  'Git changes': 'Изменения Git',
  'Detached HEAD': 'Без текущей ветки',
  'Git preview is unavailable offline.': 'Просмотр Git недоступен без сети.',
  'Reading Git status…': 'Проверяем состояние Git…',
  'Preview shortened because it exceeds the display limit.': 'Предпросмотр сокращён: превышен лимит отображения.',
  'No Git changes.': 'Изменений в Git нет.',
  'Filter files': 'Фильтр файлов',
  'No files match your filter.': 'Нет файлов, подходящих под фильтр.',
  'Select a file to see its changes.': 'Выберите файл, чтобы увидеть его изменения.',
  'This file is not tracked by Git yet.': 'Git пока не отслеживает этот файл.',
  'Diff source': 'Источник изменений',
  'Working tree': 'Рабочая копия',
  Staged: 'В индексе',
  'Reading diff…': 'Загружаем изменения…',
  'No changes in this view.': 'Здесь нет изменений.',
  'Git diff': 'Построчные изменения Git',
  'Choose a Git repository inside the project directory': 'Выберите Git-репозиторий внутри папки проектов.',
  'Invalid repository file path': 'Недопустимый путь к файлу репозитория.',
  'This project is already saved': 'Этот проект уже сохранён.',
  'The project limit has been reached': 'Достигнут предел числа проектов.',
  'Project not found': 'Проект не найден.',
  'Too many Git requests': 'Слишком много запросов к Git. Попробуйте ещё раз.',
  'Could not read the Git repository': 'Не удалось прочитать Git-репозиторий.',
  'Confirm that the project should be removed': 'Подтвердите удаление проекта из списка.',
} as const;

export type Message = keyof typeof russian;
type Language = 'en' | 'ru';
type Translate = (message: Message) => string;
const translators: Record<Language, Translate> = { en: message => message, ru: message => russian[message] };
const LanguageContext = createContext<{
  language: Language;
  chooseLanguage: (language: Language) => void;
  t: Translate;
} | null>(null);

function initialLanguage(): Language {
  try {
    const saved = localStorage.getItem('relay-language');
    if (saved === 'en' || saved === 'ru') return saved;
  } catch { /* Use the browser language when storage is unavailable. */ }
  return /^ru(?:-|$)/i.test(navigator.language) ? 'ru' : 'en';
}

export function LanguageProvider({ children }: { children: ReactNode }) {
  const [language, setLanguage] = useState(initialLanguage);
  useEffect(() => { document.documentElement.lang = language; }, [language]);

  function chooseLanguage(next: Language) {
    setLanguage(next);
    try { localStorage.setItem('relay-language', next); } catch { /* Tab-only setting. */ }
  }

  return <LanguageContext.Provider value={{ language, chooseLanguage, t: translators[language] }}>
    {children}
  </LanguageContext.Provider>;
}

export function useLanguage() {
  const value = useContext(LanguageContext);
  if (!value) throw new Error('LanguageProvider is missing');
  return value;
}

export function LanguagePicker({ className }: { className: string }) {
  const { language, chooseLanguage, t } = useLanguage();
  return <label className={className}>{t('Language')}
    <select value={language} onChange={event => chooseLanguage(event.target.value === 'ru' ? 'ru' : 'en')}>
      <option value="en" lang="en">English</option>
      <option value="ru" lang="ru">Русский</option>
    </select>
  </label>;
}

export function errorMessage(error: unknown, t: Translate) {
  if (!(error instanceof RequestError)) return t('Relay could not reach the host. Try reconnecting.');
  if (error.detail && Object.hasOwn(russian, error.detail)) return t(error.detail as Message);
  const defaults: Partial<Record<number, Message>> = {
    401: 'Sign in to continue.',
    403: 'Access was denied. Refresh and try again.',
    429: 'Too many attempts. Try again in one minute.',
    503: 'The host operation is unavailable.',
  };
  return t(defaults[error.status] ?? 'Request failed ({status}).').replace('{status}', String(error.status));
}
