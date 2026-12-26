/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        navy: {
          950: '#060913',
          900: '#0B101D',
          850: '#101726',
          800: '#162033',
          750: '#1D2A42',
          700: '#263552',
        },
        live: {
          DEFAULT: '#A3FF12',
          dim: '#8EE600',
        },
        cyan: {
          400: '#22D3EE',
          500: '#06B6D4',
        },
        gold: {
          DEFAULT: '#F59E0B',
        },
      },
      fontFamily: {
        display: ['"Space Grotesk"', 'Inter', 'system-ui', 'sans-serif'],
        sans: ['Inter', 'system-ui', 'sans-serif'],
        mono: ['"JetBrains Mono"', 'ui-monospace', 'monospace'],
      },
      animation: {
        'pulse-live': 'pulseLive 1.8s ease-in-out infinite',
        'ball-in': 'ballIn 0.28s cubic-bezier(0.16, 1, 0.3, 1)',
        'score-flash': 'scoreFlash 0.65s ease-out',
      },
      keyframes: {
        pulseLive: {
          '0%, 100%': { opacity: '1', transform: 'scale(1)' },
          '50%': { opacity: '0.45', transform: 'scale(0.85)' },
        },
        ballIn: {
          '0%': { opacity: '0', transform: 'translateY(-6px)' },
          '100%': { opacity: '1', transform: 'translateY(0)' },
        },
        scoreFlash: {
          '0%': { backgroundColor: 'rgba(163, 255, 18, 0.14)' },
          '100%': { backgroundColor: 'transparent' },
        },
      },
    },
  },
  plugins: [],
};
