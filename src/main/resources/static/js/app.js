// API 기본 URL
const API_BASE_URL = '/api/search';

// DOM 요소들
const searchInput = document.getElementById('searchInput');
const searchBtn = document.getElementById('searchBtn');
const searchResults = document.getElementById('searchResults');
const popularKeywords = document.getElementById('popularKeywords');
const searchHistory = document.getElementById('searchHistory');
const syncDataBtn = document.getElementById('syncDataBtn');
const deleteIndexBtn = document.getElementById('deleteIndexBtn');
const reindexBtn = document.getElementById('reindexBtn');
const searchTypeSelect = document.getElementById('searchTypeSelect');
const loadingSpinner = document.getElementById('loadingSpinner');
const loadingText = document.getElementById('loadingText');

// 검색 이력 (로컬 스토리지 사용)
let userSearchHistory = JSON.parse(localStorage.getItem('searchHistory') || '[]');

// 로딩 상태 관리
function showLoading(message = '처리 중...') {
    loadingText.textContent = message;
    loadingSpinner.style.display = 'block';
    syncDataBtn.disabled = true;
    deleteIndexBtn.disabled = true;
    reindexBtn.disabled = true;
    searchBtn.disabled = true;
}

function hideLoading() {
    loadingSpinner.style.display = 'none';
    syncDataBtn.disabled = false;
    deleteIndexBtn.disabled = false;
    reindexBtn.disabled = false;
    searchBtn.disabled = false;
}

// 페이지 로드 시 초기화
document.addEventListener('DOMContentLoaded', function() {
    loadPopularKeywords();
    loadSearchHistory();
    setupEventListeners();
});

// 이벤트 리스너 설정
function setupEventListeners() {
    // 검색 버튼 클릭
    searchBtn.addEventListener('click', performSearch);
    
    // 엔터 키 입력
    searchInput.addEventListener('keypress', function(e) {
        if (e.key === 'Enter') {
            performSearch();
        }
    });
    
    // 검색어 입력 시 자동완성
    searchInput.addEventListener('input', function() {
        // 실시간 검색 기능 (필요시 구현)
    });
    
    // 데이터 동기화 버튼
    syncDataBtn.addEventListener('click', syncData);
    
    // 관리 버튼들
    deleteIndexBtn.addEventListener('click', deleteIndex);
    reindexBtn.addEventListener('click', reindexAll);
}

// 검색 실행
async function performSearch() {
    const searchTerm = searchInput.value.trim();
    
    if (!searchTerm) {
        alert('검색어를 입력해주세요.');
        return;
    }
    
    // 검색 결과 로딩 표시
    showSearchLoading();
    
    try {
        // 검색 요청
        const searchFilter = {
            searchWord: searchTerm,
            searchType: searchTypeSelect.value
        };
        
        const response = await fetch(`${API_BASE_URL}/data`, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            },
            body: JSON.stringify(searchFilter)
        });
        
        if (!response.ok) {
            throw new Error('검색 요청에 실패했습니다.');
        }
        
        const data = await response.json();
        console.log('검색 결과 데이터:', data); // 디버깅용
        displaySearchResults(data);
        
        // 검색 이력에 추가
        addToSearchHistory(searchTerm);
        
    } catch (error) {
        console.error('검색 오류:', error);
        showError('검색 중 오류가 발생했습니다.');
    }
}

// 데이터 동기화 함수
async function syncData() {
    if (!confirm('PostgreSQL 데이터를 OpenSearch로 동기화하시겠습니까?')) {
        return;
    }
    
    showLoading('데이터 동기화 중...');
    
    try {
        const response = await fetch('/api/sync/data', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            }
        });
        
        const data = await response.json();
        if (data.success) {
            alert(`동기화 완료: ${data.message}`);
        } else {
            alert('동기화 실패: ' + data.error);
        }
    } catch (error) {
        console.error('동기화 오류:', error);
        alert('동기화 중 오류가 발생했습니다.');
    } finally {
        hideLoading();
    }
}

// 인덱스 삭제 함수
async function deleteIndex() {
    if (!confirm('OpenSearch 인덱스를 삭제하시겠습니까? 모든 데이터가 삭제됩니다.')) {
        return;
    }
    
    showLoading('인덱스 삭제 중...');
    
    try {
        const response = await fetch('/api/sync/index', {
            method: 'DELETE',
            headers: {
                'Content-Type': 'application/json',
            }
        });
        
        const data = await response.json();
        if (data.success) {
            alert('인덱스 삭제 완료: ' + data.message);
        } else {
            alert('인덱스 삭제 실패: ' + data.error);
        }
    } catch (error) {
        console.error('인덱스 삭제 오류:', error);
        alert('인덱스 삭제 중 오류가 발생했습니다.');
    } finally {
        hideLoading();
    }
}

// 전체 재인덱싱 함수
async function reindexAll() {
    if (!confirm('전체 재인덱싱을 수행하시겠습니까? 기존 인덱스가 삭제되고 새로 생성됩니다.')) {
        return;
    }
    
    showLoading('전체 재인덱싱 중...');
    
    try {
        const response = await fetch('/api/sync/reindex', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
            }
        });
        
        const data = await response.json();
        if (data.success) {
            alert('전체 재인덱싱 완료: ' + data.message);
        } else {
            alert('전체 재인덱싱 실패: ' + data.error);
        }
    } catch (error) {
        console.error('전체 재인덱싱 오류:', error);
        alert('전체 재인덱싱 중 오류가 발생했습니다.');
    } finally {
        hideLoading();
    }
}

// 검색 결과 표시
function displaySearchResults(data) {
    searchResults.innerHTML = '';
    
    if (!data.success) {
        showError(data.error || '검색 중 오류가 발생했습니다.');
        return;
    }
    
    if (data.total === 0) {
        searchResults.innerHTML = `
            <div class="no-results">
                <i class="fas fa-search fa-3x mb-3 text-muted"></i>
                <h5>검색 결과가 없습니다</h5>
                <p class="text-muted">다른 검색어를 시도해보세요.</p>
            </div>
        `;
        return;
    }
    
    // 검색 통계 표시
    const statsCard = document.createElement('div');
    statsCard.className = 'result-card';
    statsCard.innerHTML = `
        <div class="d-flex justify-content-between align-items-center">
            <h6 class="mb-0">
                <i class="fas fa-chart-bar me-2 text-primary"></i>
                검색 결과: ${data.total}개
            </h6>
            <small class="text-muted">최대 점수: ${data.maxScore !== null && data.maxScore !== undefined ? data.maxScore.toFixed(3) : 'N/A'}</small>
        </div>
    `;
    searchResults.appendChild(statsCard);
    
    // 검색 결과 목록 표시
    if (data.hits && data.hits.length > 0) {
        data.hits.forEach((hit, index) => {
            const source = hit._source;
            const score = hit._score;
            console.log(`검색 결과 ${index + 1}:`, source); // 디버깅용
            
            const resultCard = document.createElement('div');
            resultCard.className = 'result-card';
            resultCard.innerHTML = `
                <div class="d-flex justify-content-between align-items-start mb-2">
                    <h6 class="mb-1 text-primary">${source.title || '제목 없음'}</h6>
                    <span class="badge bg-success">${score !== null && score !== undefined ? score.toFixed(3) : 'N/A'}</span>
                </div>
                <p class="text-muted mb-2">${source.description || '설명 없음'}</p>
                <div class="d-flex justify-content-between align-items-center">
                    <div>
                        <small class="text-muted">
                            <i class="fas fa-tag me-1"></i>${source.keyword && source.keyword.trim() !== '' ? source.keyword : '키워드 없음'}
                        </small>
                        <small class="text-muted ms-3">
                            <i class="fas fa-link me-1"></i>${source.landing_page && source.landing_page.trim() !== '' ? source.landing_page : '링크 없음'}
                        </small>
                    </div>
                    <div>
                        <small class="text-muted">
                            <i class="fas fa-folder me-1"></i>${source.concept_name && source.concept_name.trim() !== '' ? source.concept_name : '개념 없음'}
                        </small>
                    </div>
                </div>
            `;
            searchResults.appendChild(resultCard);
        });
    }
    
    // 검색어를 이력에 추가
    addToSearchHistory(searchInput.value.trim());
}





// 인기 키워드 로드
function loadPopularKeywords() {
    // 샘플 데이터 표시
    displayPopularKeywords(['재난', '행정', '사회', '국방', '법률', '행정', '의료', '에너지'])
}

// 인기 키워드 표시
function displayPopularKeywords(keywords) {
    popularKeywords.innerHTML = '';
    
    keywords.forEach(keyword => {
        const tag = document.createElement('span');
        tag.className = 'keyword-tag';
        tag.textContent = keyword;
        tag.addEventListener('click', () => {
            searchInput.value = keyword;
            performSearch();
        });
        popularKeywords.appendChild(tag);
    });
}

// 검색 이력 로드
function loadSearchHistory() {
    if (userSearchHistory.length === 0) {
        searchHistory.innerHTML = '<p class="text-muted">검색 이력이 없습니다.</p>';
        return;
    }
    
    searchHistory.innerHTML = '';
    userSearchHistory.slice(0, 5).forEach(term => {
        const historyItem = document.createElement('div');
        historyItem.className = 'history-item d-flex justify-content-between align-items-center';
        historyItem.innerHTML = `
            <div class="search-term-container">
                <i class="fas fa-clock me-2 text-muted"></i>
                ${term}
            </div>
            <button class="btn btn-sm btn-outline-danger" onclick="removeFromSearchHistory('${term}')" title="삭제">
                <i class="fas fa-times"></i>
            </button>
        `;
        
        // 클릭 이벤트 (검색어 부분만)
        const searchTermContainer = historyItem.querySelector('.search-term-container');
        searchTermContainer.addEventListener('click', () => {
            searchInput.value = term;
            performSearch();
        });
        searchHistory.appendChild(historyItem);
    });
}

// 검색 이력에 추가
function addToSearchHistory(searchTerm) {
    // 중복 제거
    userSearchHistory = userSearchHistory.filter(term => term !== searchTerm);
    
    // 맨 앞에 추가
    userSearchHistory.unshift(searchTerm);
    
    // 최대 10개까지만 유지
    if (userSearchHistory.length > 50) {
        userSearchHistory = userSearchHistory.slice(0, 50);
    }
    
    // 로컬 스토리지에 저장
    localStorage.setItem('searchHistory', JSON.stringify(userSearchHistory));
    
    // 화면 업데이트
    loadSearchHistory();
}

// 검색 이력에서 삭제
function removeFromSearchHistory(searchTerm) {
    userSearchHistory = userSearchHistory.filter(term => term !== searchTerm);
    localStorage.setItem('searchHistory', JSON.stringify(userSearchHistory));
    loadSearchHistory();
}

// 검색 결과 로딩 표시
function showSearchLoading() {
    searchResults.innerHTML = `
        <div class="loading">
            <div class="spinner-border text-primary mb-3" role="status">
                <span class="visually-hidden">Loading...</span>
            </div>
            <h5>검색 중...</h5>
        </div>
    `;
}

// 오류 표시
function showError(message) {
    searchResults.innerHTML = `
        <div class="no-results">
            <i class="fas fa-exclamation-triangle fa-3x mb-3 text-warning"></i>
            <h5>오류가 발생했습니다</h5>
            <p class="text-muted">${message}</p>
        </div>
    `;
}

 