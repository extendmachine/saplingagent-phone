const chinese = navigator.language.startsWith('zh');
document.documentElement.lang = chinese ? 'zh-Hans' : 'en';
document.querySelector('#title').textContent = chinese ? '这里是你的应用' : 'This is your app';
document.querySelector('#text').textContent = chinese
  ? '在“AI 对话”里说出你想要的页面，它会出现在这里。'
  : 'Describe the page you want in AI chat and it appears here.';
