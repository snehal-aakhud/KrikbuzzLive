/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        navy: {
          950: '#050A14',
          900: '#070E1C',
          850: '#0B1426',
          800: '#0F1B33',
          750: '#152442',
          700: '#1E3156',
        },
        live: {
          DEFAULT: '#00E676',
          dim: '#00C866',
        },
        gold: {
          DEFAULT: '#F59E0B',
        },
      },
      fontFamily: {
        display: ['"Space Grotesk"', 'Inter', 'system-ui', 'sans-serif'],
        sans: ['Inter', 'system-ui', 'sans-serif'],
      },
      animation: {
        'pulse-live': 'pulseLive 1.8s ease-in-out infinite',
        'ball-in': 'ballIn 0.35s ease-out',
        'score-flash': 'scoreFlash 0.6s ease-out',
      },
      keyframes: {
        pulseLive: {
          '0%, 100%': { opacity: '1', transform: 'scale(1)' },
          '50%': { opacity: '0.45', transform: 'scale(0.85)' },
        },
        ballIn: {
          '0%': { opacity: '0', transform: 'translateY(-8px) scale(0.98)' },
          '100%': { opacity: '1', transform: 'translateY(0) scale(1)' },
        },
        scoreFlash: {
          '0%': { backgroundColor: 'rgba(0, 230, 118, 0.22)' },
          '100%': { backgroundColor: 'transparent' },
        },
      },
    },
  },
  plugins: [],
};
