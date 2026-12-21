/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        cryo: {
          50: '#f0faff',
          100: '#dff4ff',
          200: '#b8e8ff',
          300: '#7ad5ff',
          400: '#38bdf8',
          500: '#0ea5e9',
          600: '#0284c7',
          700: '#0369a1',
          800: '#075985',
          900: '#0c4a6e',
          950: '#082f49',
        },
        ice: {
          50: '#f7fcff',
          100: '#eaf6fd',
          200: '#d2edfc',
          300: '#b4e1fa',
        },
      },
      fontFamily: {
        sans: ['Inter', 'Segoe UI', 'system-ui', '-apple-system', 'sans-serif'],
      },
      boxShadow: {
        frost: '0 8px 30px -12px rgba(14, 165, 233, 0.18)',
        'frost-sm': '0 2px 12px -4px rgba(14, 165, 233, 0.14)',
      },
    },
  },
  plugins: [],
};
