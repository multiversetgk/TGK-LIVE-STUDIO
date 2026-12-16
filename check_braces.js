const fs = require('fs');
const content = fs.readFileSync('src/components/prisma-live/ui/PremiumComponents.tsx', 'utf8');
const lines = content.split('\n');
let braceCount = 0;
let inFunction = false;
let functionStart = 0;
for (let i = 0; i < lines.length; i++) {
  const line = lines[i];
  for (const char of line) {
    if (char === '{') {
      braceCount++;
      if (!inFunction && line.trim().startsWith('export function')) {
        inFunction = true;
        functionStart = i + 1;
      }
    }
    if (char === '}') {
      braceCount--;
      if (inFunction && braceCount === 0) {
        console.log('Function closed at line', i + 1, '(started at', functionStart, ')');
        inFunction = false;
      }
    }
  }
  console.log('Final brace count:', braceCount);